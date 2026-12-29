package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.BookingResource;
import com.clinicbot.domain.BookingServiceItem;
import com.clinicbot.domain.CalendarBlackout;
import com.clinicbot.domain.GoogleBusyBlock;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WorkingHours;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.BookingResourceRepository;
import com.clinicbot.repository.BookingServiceItemRepository;
import com.clinicbot.repository.CalendarBlackoutRepository;
import com.clinicbot.repository.GoogleBusyBlockRepository;
import com.clinicbot.repository.WorkingHoursRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Internal booking calendar: services/duration, staff/resource, working hours,
 * buffer, blackouts, Google busy blocks. A pending request holds its slot until
 * holdExpiresAt; only team confirm (or the tenant's existing auto-confirm
 * setting) makes it CONFIRMED. When the calendar is disabled the bot must use
 * the team-confirm preference flow and never offer real slots.
 */
@Service
public class BookingCalendarService {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");

    private final BookingServiceItemRepository serviceRepo;
    private final BookingResourceRepository resourceRepo;
    private final WorkingHoursRepository hoursRepo;
    private final CalendarBlackoutRepository blackoutRepo;
    private final GoogleBusyBlockRepository busyRepo;
    private final BookingRequestRepository bookingRepo;
    private final BookingAvailabilityService availability;

    public BookingCalendarService(BookingServiceItemRepository serviceRepo,
                                  BookingResourceRepository resourceRepo,
                                  WorkingHoursRepository hoursRepo,
                                  CalendarBlackoutRepository blackoutRepo,
                                  GoogleBusyBlockRepository busyRepo,
                                  BookingRequestRepository bookingRepo,
                                  BookingAvailabilityService availability) {
        this.serviceRepo = serviceRepo;
        this.resourceRepo = resourceRepo;
        this.hoursRepo = hoursRepo;
        this.blackoutRepo = blackoutRepo;
        this.busyRepo = busyRepo;
        this.bookingRepo = bookingRepo;
        this.availability = availability;
    }

    public boolean enabled(Tenant tenant) {
        return tenant != null && Boolean.TRUE.equals(tenant.getCalendarEnabled());
    }

    public int slotMinutes(Tenant t) { return pos(t.getCalendarSlotMinutes(), 30); }
    public int bufferMinutes(Tenant t) { return t.getCalendarBufferMinutes() == null ? 0 : Math.max(0, t.getCalendarBufferMinutes()); }
    public int reminderHours(Tenant t) { return pos(t.getCalendarReminderHours(), 24); }
    public int holdHours(Tenant t) { return pos(t.getCalendarHoldHours(), 24); }
    private int pos(Integer v, int dflt) { return v == null || v <= 0 ? dflt : v; }

    /** Seed Mon–Sat 10:00–18:00, Sun closed (matches the old hardcoded calendar). */
    @Transactional
    public void ensureDefaults(Tenant tenant) {
        if (!hoursRepo.findByTenantIdOrderByDayOfWeekAsc(tenant.getId()).isEmpty()) return;
        for (int dow = 1; dow <= 7; dow++) {
            WorkingHours h = new WorkingHours();
            h.setTenantId(tenant.getId());
            h.setDayOfWeek(dow);
            h.setOpenTime("10:00");
            h.setCloseTime("18:00");
            h.setClosed(dow == 7);
            hoursRepo.save(h);
        }
    }

    public BookingServiceItem matchService(Tenant tenant, String treatment) {
        List<BookingServiceItem> services = serviceRepo.findByTenantIdOrderByNameAsc(tenant.getId());
        BookingServiceItem firstActive = null;
        String needle = treatment == null ? "" : treatment.trim().toLowerCase();
        for (BookingServiceItem s : services) {
            if (!s.isActive()) continue;
            if (firstActive == null) firstActive = s;
            if (!needle.isEmpty() && (needle.contains(s.getName().toLowerCase())
                    || s.getName().toLowerCase().contains(needle))) return s;
        }
        return firstActive;
    }

    public int durationFor(Tenant tenant, BookingServiceItem svc) {
        return svc != null ? Math.max(5, svc.getDurationMinutes()) : slotMinutes(tenant);
    }

    public int bufferFor(Tenant tenant, BookingServiceItem svc) {
        return svc != null ? Math.max(0, svc.getBufferMinutes()) : bufferMinutes(tenant);
    }

    /**
     * Free slot starts on a date. resourceId null = any resource (slot free if
     * at least one active resource is free; with no resources, business-level).
     */
    public List<Instant> availableSlots(Tenant tenant, LocalDate date, Long serviceId, Long resourceId) {
        List<Instant> out = new ArrayList<Instant>();
        if (!enabled(tenant)) return out;
        ensureDefaults(tenant);
        BookingServiceItem svc = serviceId == null ? null
                : serviceRepo.findById(serviceId).orElse(null);
        if (svc != null && !svc.getTenantId().equals(tenant.getId())) svc = null;
        int duration = durationFor(tenant, svc);
        int buffer = bufferFor(tenant, svc);
        int step = slotMinutes(tenant);

        List<BookingResource> resources = new ArrayList<BookingResource>();
        for (BookingResource r : resourceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (r.isActive() && (resourceId == null || resourceId.equals(r.getId()))) resources.add(r);
        }
        if (resourceId != null && resources.isEmpty()) return out;

        Instant dayStart = date.atStartOfDay(ZONE).toInstant();
        Instant dayEnd = date.plusDays(1).atStartOfDay(ZONE).toInstant();
        List<BookingRequest> held = bookingRepo
                .findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                        tenant.getId(),
                        Arrays.asList(BookingRequest.CONFIRMED, BookingRequest.SENT_TO_RECEPTIONIST),
                        dayStart.minusSeconds(86400), dayEnd);
        List<CalendarBlackout> blackouts = blackoutRepo.findByTenantIdOrderByStartAtAsc(tenant.getId());
        List<GoogleBusyBlock> busy = busyRepo.findByTenantIdAndEndAtAfterAndStartAtBefore(
                tenant.getId(), dayStart, dayEnd);
        Instant now = Instant.now();

        // Candidate windows: per resource hours, or business hours when no resources.
        List<Long> scopes = new ArrayList<Long>();
        if (resources.isEmpty()) scopes.add(null);
        else for (BookingResource r : resources) scopes.add(r.getId());

        java.util.TreeSet<Instant> free = new java.util.TreeSet<Instant>();
        for (Long scope : scopes) {
            WorkingHours h = hoursFor(tenant, date.getDayOfWeek().getValue(), scope);
            if (h == null || h.isClosed()) continue;
            LocalTime open = parseTime(h.getOpenTime(), LocalTime.of(10, 0));
            LocalTime close = parseTime(h.getCloseTime(), LocalTime.of(18, 0));
            LocalTime breakStart = parseTimeOrNull(h.getBreakStartTime());
            LocalTime breakEnd = parseTimeOrNull(h.getBreakEndTime());
            boolean hasBreak = breakStart != null && breakEnd != null && breakStart.isBefore(breakEnd);
            LocalTime t = open;
            while (!t.plusMinutes(duration).isAfter(close)) {
                // Rest hour: slot overlapping the break is not free; ending exactly
                // at break start or starting exactly at break end is free.
                if (hasBreak && t.isBefore(breakEnd) && t.plusMinutes(duration).isAfter(breakStart)) {
                    t = t.plusMinutes(step);
                    continue;
                }
                Instant start = LocalDateTime.of(date, t).atZone(ZONE).toInstant();
                Instant end = start.plusSeconds(duration * 60L);
                Instant blockedUntil = end.plusSeconds(buffer * 60L);
                if (!availability.isTooSoon(start, now)
                        && !overlapsBlackout(blackouts, scope, start, blockedUntil)
                        && !overlapsBusy(busy, start, end)
                        && !overlapsHeld(held, scope, start, blockedUntil, now, null)) {
                    free.add(start);
                }
                t = t.plusMinutes(step);
            }
        }
        out.addAll(free);
        return out;
    }

    /**
     * Slot for the customer's preferred day/time text. An explicit calendar
     * date (+time) is preserved exactly — never slid to today or another
     * hour; null when that exact slot is unavailable so the team reschedules
     * explicitly. Vague preferences keep next-free-slot behaviour.
     */
    public Instant resolveRealSlot(Tenant tenant, String preferredDate, String preferredTime,
                                   Long serviceId, Long resourceId) {
        if (!enabled(tenant)) return null;
        BookingAvailabilityService.ParsedHint parsed =
                availability.parseDetail(preferredDate, preferredTime, LocalDate.now(ZONE));
        LocalDateTime hint = parsed == null ? null : parsed.dateTime;
        if (parsed != null && parsed.explicitDate) {
            if (hint.toLocalDate().isBefore(LocalDate.now(ZONE))) return null;
            List<Instant> daySlots = availableSlots(tenant, hint.toLocalDate(), serviceId, resourceId);
            if (parsed.explicitTime) {
                Instant exact = hint.atZone(ZONE).toInstant();
                return daySlots.contains(exact) ? exact : null;
            }
            return daySlots.isEmpty() ? null : daySlots.get(0);
        }
        LocalDate startDay = hint != null ? hint.toLocalDate() : LocalDate.now(ZONE);
        if (startDay.isBefore(LocalDate.now(ZONE))) startDay = LocalDate.now(ZONE);
        LocalTime prefer = hint != null && !(hint.getHour() == 0 && hint.getMinute() == 0)
                ? hint.toLocalTime() : null;
        for (int d = 0; d < 14; d++) {
            LocalDate date = startDay.plusDays(d);
            List<Instant> slots = availableSlots(tenant, date, serviceId, resourceId);
            for (Instant s : slots) {
                if (d == 0 && prefer != null
                        && s.atZone(ZONE).toLocalTime().isBefore(prefer)) continue;
                return s;
            }
        }
        return null;
    }

    /** Hold a slot for a pending request. Returns false if the slot is taken. */
    @Transactional
    public boolean holdSlot(Tenant tenant, BookingRequest booking, Instant start,
                            Long serviceId, Long resourceId) {
        if (start == null) return false;
        BookingServiceItem svc = serviceId == null ? null : serviceRepo.findById(serviceId).orElse(null);
        int duration = durationFor(tenant, svc);
        Instant end = start.plusSeconds(duration * 60L);
        if (!isFree(tenant, start, end.plusSeconds(bufferFor(tenant, svc) * 60L), resourceId, booking.getId())) {
            return false;
        }
        booking.setSlotStart(start);
        booking.setSlotEnd(end);
        booking.setServiceId(serviceId);
        booking.setResourceId(resourceId != null ? resourceId : firstFreeResource(tenant, start, end, booking.getId()));
        booking.setHoldExpiresAt(Instant.now().plusSeconds(holdHours(tenant) * 3600L));
        return true;
    }

    public boolean isFree(Tenant tenant, Instant start, Instant blockedUntil, Long resourceId, Long excludeBookingId) {
        List<BookingRequest> held = bookingRepo
                .findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                        tenant.getId(),
                        Arrays.asList(BookingRequest.CONFIRMED, BookingRequest.SENT_TO_RECEPTIONIST),
                        start.minusSeconds(86400), blockedUntil);
        if (overlapsHeld(held, resourceId, start, blockedUntil, Instant.now(), excludeBookingId)) return false;
        if (overlapsBlackout(blackoutRepo.findByTenantIdOrderByStartAtAsc(tenant.getId()),
                resourceId, start, blockedUntil)) return false;
        List<GoogleBusyBlock> busy = busyRepo.findByTenantIdAndEndAtAfterAndStartAtBefore(tenant.getId(), start, blockedUntil);
        return !overlapsBusy(busy, start, blockedUntil);
    }

    private Long firstFreeResource(Tenant tenant, Instant start, Instant end, Long excludeId) {
        for (BookingResource r : resourceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (r.isActive() && isFree(tenant, start, end, r.getId(), excludeId)) return r.getId();
        }
        return null;
    }

    private WorkingHours hoursFor(Tenant tenant, int dow, Long resourceId) {
        WorkingHours business = null;
        for (WorkingHours h : hoursRepo.findByTenantIdOrderByDayOfWeekAsc(tenant.getId())) {
            if (h.getDayOfWeek() != dow) continue;
            if (resourceId != null && resourceId.equals(h.getResourceId())) return h;
            if (h.getResourceId() == null) business = h;
        }
        return business;
    }

    private boolean overlapsHeld(List<BookingRequest> held, Long resourceId, Instant start,
                                 Instant blockedUntil, Instant now, Long excludeId) {
        for (BookingRequest b : held) {
            if (excludeId != null && excludeId.equals(b.getId())) continue;
            if (b.getSlotStart() == null) continue;
            // Expired holds no longer block.
            if (BookingRequest.SENT_TO_RECEPTIONIST.equals(b.getStatus())
                    && b.getHoldExpiresAt() != null && b.getHoldExpiresAt().isBefore(now)) continue;
            if (resourceId != null && b.getResourceId() != null && !resourceId.equals(b.getResourceId())) continue;
            Instant otherEnd = b.getSlotEnd() != null ? b.getSlotEnd()
                    : b.getSlotStart().plusSeconds(30 * 60L);
            if (b.getSlotStart().isBefore(blockedUntil) && start.isBefore(otherEnd)) return true;
        }
        return false;
    }

    private boolean overlapsBlackout(List<CalendarBlackout> blackouts, Long resourceId, Instant start, Instant end) {
        for (CalendarBlackout b : blackouts) {
            if (resourceId != null && b.getResourceId() != null && !resourceId.equals(b.getResourceId())) continue;
            if (b.getStartAt().isBefore(end) && start.isBefore(b.getEndAt())) return true;
        }
        return false;
    }

    private boolean overlapsBusy(List<GoogleBusyBlock> busy, Instant start, Instant end) {
        for (GoogleBusyBlock b : busy) {
            if (b.getStartAt().isBefore(end) && start.isBefore(b.getEndAt())) return true;
        }
        return false;
    }

    static LocalTime parseTimeOrNull(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try {
            String[] p = s.trim().split(":");
            return LocalTime.of(Integer.parseInt(p[0]), p.length > 1 ? Integer.parseInt(p[1]) : 0);
        } catch (Exception e) {
            return null;
        }
    }

    static LocalTime parseTime(String s, LocalTime dflt) {
        if (s == null) return dflt;
        try {
            String[] p = s.trim().split(":");
            return LocalTime.of(Integer.parseInt(p[0]), p.length > 1 ? Integer.parseInt(p[1]) : 0);
        } catch (Exception e) {
            return dflt;
        }
    }
}
