package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.BookingResource;
import com.clinicbot.domain.BookingServiceItem;
import com.clinicbot.domain.Branch;
import com.clinicbot.domain.CalendarBlackout;
import com.clinicbot.domain.CalendarCapacityOverride;
import com.clinicbot.domain.GoogleBusyBlock;
import com.clinicbot.domain.StaffShiftOverride;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WorkingHours;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.BookingResourceRepository;
import com.clinicbot.repository.BookingServiceItemRepository;
import com.clinicbot.repository.BranchRepository;
import com.clinicbot.repository.CalendarBlackoutRepository;
import com.clinicbot.repository.CalendarCapacityOverrideRepository;
import com.clinicbot.repository.GoogleBusyBlockRepository;
import com.clinicbot.repository.StaffShiftOverrideRepository;
import com.clinicbot.repository.TenantRepository;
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
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Internal booking calendar with configurable capacity.
 *
 * Capacity is never a hardcoded global number: date override wins, then
 * service, branch, weekday working-hours, tenant default, and finally the
 * staff roster available/skilled at that exact time. Google busy intervals
 * and Antcore confirmed/pending holds count as occupancy; a slot is offered
 * only while occupancy is below that day/time capacity.
 */
@Service
public class BookingCalendarService {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");
    public static final String FLOW_AUTO = "AUTO_BOOK_IF_AVAILABLE";
    public static final String FLOW_TEAM = "TEAM_CONFIRM_FIRST";

    private final BookingServiceItemRepository serviceRepo;
    private final BookingResourceRepository resourceRepo;
    private final WorkingHoursRepository hoursRepo;
    private final CalendarBlackoutRepository blackoutRepo;
    private final GoogleBusyBlockRepository busyRepo;
    private final BookingRequestRepository bookingRepo;
    private final BookingAvailabilityService availability;
    private BranchRepository branchRepo;
    private CalendarCapacityOverrideRepository capacityOverrideRepo;
    private StaffShiftOverrideRepository shiftOverrideRepo;
    private TenantRepository tenantRepo;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBranchRepo(BranchRepository branchRepo) { this.branchRepo = branchRepo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCapacityOverrideRepo(CalendarCapacityOverrideRepository repo) { this.capacityOverrideRepo = repo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setShiftOverrideRepo(StaffShiftOverrideRepository repo) { this.shiftOverrideRepo = repo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTenantRepo(TenantRepository tenantRepo) { this.tenantRepo = tenantRepo; }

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

    public static final class DurationPlan {
        public final List<BookingServiceItem> services;
        public final int durationMinutes;
        public final int bufferMinutes;
        public final boolean known;
        DurationPlan(List<BookingServiceItem> services, int durationMinutes, int bufferMinutes, boolean known) {
            this.services = services;
            this.durationMinutes = durationMinutes;
            this.bufferMinutes = bufferMinutes;
            this.known = known;
        }
        public Long firstServiceId() { return services.isEmpty() ? null : services.get(0).getId(); }
        public String serviceIdsCsv() {
            StringBuilder sb = new StringBuilder();
            for (BookingServiceItem s : services) {
                if (sb.length() > 0) sb.append(',');
                sb.append(s.getId());
            }
            return sb.length() == 0 ? null : sb.toString();
        }
    }

    public static final class SlotInfo {
        public final Instant start;
        public final Instant end;
        public final int capacity;
        public final int occupied;
        public final int remaining;
        public final int durationMinutes;
        SlotInfo(Instant start, Instant end, int capacity, int occupied, int durationMinutes) {
            this.start = start; this.end = end; this.capacity = capacity;
            this.occupied = occupied; this.remaining = Math.max(0, capacity - occupied);
            this.durationMinutes = durationMinutes;
        }
    }

    public boolean enabled(Tenant tenant) {
        return tenant != null && Boolean.TRUE.equals(tenant.getCalendarEnabled());
    }

    /** Explicit flow mode; old rows follow the existing auto-confirm setting. */
    public String flowMode(Tenant tenant) {
        if (tenant != null && FLOW_TEAM.equals(tenant.getBookingFlowMode())) return FLOW_TEAM;
        if (tenant != null && FLOW_AUTO.equals(tenant.getBookingFlowMode())) return FLOW_AUTO;
        return tenant != null && tenant.isBookingAutoConfirm() ? FLOW_AUTO : FLOW_TEAM;
    }

    public boolean autoBookIfAvailable(Tenant tenant) {
        return enabled(tenant) && FLOW_AUTO.equals(flowMode(tenant));
    }

    public int slotMinutes(Tenant t) { return pos(t.getCalendarSlotMinutes(), 30); }
    public int bufferMinutes(Tenant t) { return t.getCalendarBufferMinutes() == null ? 0 : Math.max(0, t.getCalendarBufferMinutes()); }
    public int reminderHours(Tenant t) { return pos(t.getCalendarReminderHours(), 24); }
    public int holdHours(Tenant t) { return pos(t.getCalendarHoldHours(), 24); }
    private int pos(Integer v, int dflt) { return v == null || v <= 0 ? dflt : v; }
    private Integer positive(Integer v) { return v == null || v <= 0 ? null : v; }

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
        List<BookingServiceItem> matched = matchServices(tenant, treatment);
        if (!matched.isEmpty()) return matched.get(0);
        for (BookingServiceItem s : serviceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (s.isActive()) return s;
        }
        return null;
    }

    /** Every configured service named in the request, in request order. */
    public List<BookingServiceItem> matchServices(Tenant tenant, String treatment) {
        String needle = treatment == null ? "" : treatment.trim().toLowerCase();
        List<BookingServiceItem> out = new ArrayList<BookingServiceItem>();
        if (needle.isEmpty()) return out;
        List<Object[]> hits = new ArrayList<Object[]>();
        for (BookingServiceItem s : serviceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (!s.isActive() || s.getName() == null) continue;
            String name = s.getName().trim().toLowerCase();
            if (name.isEmpty()) continue;
            int at = needle.indexOf(name);
            if (at >= 0) hits.add(new Object[]{Integer.valueOf(at), s});
            else if (name.contains(needle)) hits.add(new Object[]{Integer.valueOf(0), s});
        }
        Collections.sort(hits, new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) {
                return ((Integer) a[0]).compareTo((Integer) b[0]);
            }
        });
        Set<Long> seen = new HashSet<Long>();
        for (Object[] hit : hits) {
            BookingServiceItem s = (BookingServiceItem) hit[1];
            if (s.getId() == null || seen.add(s.getId())) out.add(s);
        }
        return out;
    }

    /**
     * Duration from the service menu. Multiple treatments sum duration and
     * buffer. If a menu exists but the treatment is not on it, duration is
     * unknown: caller must ask the team and must not auto-book.
     */
    public DurationPlan durationPlan(Tenant tenant, String treatment) {
        List<BookingServiceItem> matched = matchServices(tenant, treatment);
        if (!matched.isEmpty()) return planFor(tenant, matched);
        boolean menuExists = false;
        for (BookingServiceItem s : serviceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (s.isActive()) { menuExists = true; break; }
        }
        if (menuExists) return new DurationPlan(matched, 0, 0, false);
        return new DurationPlan(matched, slotMinutes(tenant), bufferMinutes(tenant), true);
    }

    public DurationPlan durationPlanForService(Tenant tenant, Long serviceId) {
        if (serviceId == null) return durationPlan(tenant, null);
        BookingServiceItem svc = ownService(tenant, serviceId);
        if (svc == null) return new DurationPlan(new ArrayList<BookingServiceItem>(), 0, 0, false);
        return planFor(tenant, Collections.singletonList(svc));
    }

    private DurationPlan planFor(Tenant tenant, List<BookingServiceItem> services) {
        int duration = 0;
        int buffer = 0;
        for (BookingServiceItem s : services) {
            duration += Math.max(5, s.getDurationMinutes());
            buffer += Math.max(0, s.getBufferMinutes());
        }
        return new DurationPlan(services, duration, buffer, duration > 0);
    }

    public int durationFor(Tenant tenant, BookingServiceItem svc) {
        return svc != null ? Math.max(5, svc.getDurationMinutes()) : slotMinutes(tenant);
    }

    public int bufferFor(Tenant tenant, BookingServiceItem svc) {
        return svc != null ? Math.max(0, svc.getBufferMinutes()) : bufferMinutes(tenant);
    }

    private BookingServiceItem ownService(Tenant tenant, Long serviceId) {
        if (serviceId == null) return null;
        BookingServiceItem svc = serviceRepo.findById(serviceId).orElse(null);
        return svc != null && tenant.getId().equals(svc.getTenantId()) ? svc : null;
    }

    public List<Instant> availableSlots(Tenant tenant, LocalDate date, Long serviceId, Long resourceId) {
        return availableSlots(tenant, date, serviceId, resourceId, null, null);
    }

    public List<Instant> availableSlots(Tenant tenant, LocalDate date, Long serviceId, Long resourceId,
                                        Long branchId, DurationPlan plan) {
        List<Instant> out = new ArrayList<Instant>();
        for (SlotInfo slot : availableSlotDetails(tenant, date, serviceId, resourceId, branchId, plan)) {
            out.add(slot.start);
        }
        return out;
    }

    public List<SlotInfo> availableSlotDetails(Tenant tenant, LocalDate date, Long serviceId, Long resourceId,
                                               Long branchId, DurationPlan plan) {
        List<SlotInfo> out = new ArrayList<SlotInfo>();
        if (!enabled(tenant)) return out;
        ensureDefaults(tenant);
        DurationPlan effectivePlan = plan != null ? plan : durationPlanForService(tenant, serviceId);
        if (!effectivePlan.known) return out;
        int duration = effectivePlan.durationMinutes;
        int buffer = effectivePlan.bufferMinutes;
        int step = slotMinutes(tenant);

        List<BookingResource> resources = activeResources(tenant, branchId);
        if (resourceId != null) {
            boolean found = false;
            for (BookingResource r : resources) if (resourceId.equals(r.getId())) found = true;
            if (!found) return out;
        }

        Instant dayStart = date.atStartOfDay(ZONE).toInstant();
        Instant dayEnd = date.plusDays(1).atStartOfDay(ZONE).toInstant();
        List<BookingRequest> held = heldBookings(tenant, dayStart.minusSeconds(86400), dayEnd);
        List<CalendarBlackout> blackouts = blackoutRepo.findByTenantIdOrderByStartAtAsc(tenant.getId());
        List<GoogleBusyBlock> busy = busyRepo.findByTenantIdAndEndAtAfterAndStartAtBefore(
                tenant.getId(), dayStart, dayEnd);
        Instant now = Instant.now();

        WorkingHours business = hoursFor(tenant, date.getDayOfWeek().getValue(), null, branchId);
        WorkingHours scopeHours = resourceId == null ? business
                : hoursFor(tenant, date.getDayOfWeek().getValue(), resourceId, branchId);
        StaffShiftOverride scopeShift = resourceId == null ? null : shiftOverride(tenant, resourceId, date);
        if (scopeShift != null && scopeShift.isClosed()) return out;
        if (scopeHours == null && scopeShift == null) return out;
        if (scopeHours != null && scopeHours.isClosed() && scopeShift == null && resourceId != null) return out;
        LocalTime open = parseTime(scopeShift != null ? scopeShift.getOpenTime()
                : scopeHours == null ? null : scopeHours.getOpenTime(), LocalTime.of(10, 0));
        LocalTime close = parseTime(scopeShift != null ? scopeShift.getCloseTime()
                : scopeHours == null ? null : scopeHours.getCloseTime(), LocalTime.of(18, 0));
        LocalTime breakStart = parseTimeOrNull(scopeShift != null ? scopeShift.getBreakStartTime()
                : scopeHours == null ? null : scopeHours.getBreakStartTime());
        LocalTime breakEnd = parseTimeOrNull(scopeShift != null ? scopeShift.getBreakEndTime()
                : scopeHours == null ? null : scopeHours.getBreakEndTime());
        if (resourceId == null) {
            // Roster shifts can start earlier / finish later than business hours.
            for (BookingResource resource : resources) {
                StaffShiftOverride shift = shiftOverride(tenant, resource.getId(), date);
                WorkingHours own = hoursFor(tenant, date.getDayOfWeek().getValue(),
                        resource.getId(), resource.getBranchId());
                if (shift != null && !shift.isClosed()) {
                    LocalTime shiftOpen = parseTime(shift.getOpenTime(), open);
                    LocalTime shiftClose = parseTime(shift.getCloseTime(), close);
                    if (shiftOpen.isBefore(open)) open = shiftOpen;
                    if (shiftClose.isAfter(close)) close = shiftClose;
                } else if (shift == null && own != null && !own.isClosed()) {
                    LocalTime ownOpen = parseTime(own.getOpenTime(), open);
                    LocalTime ownClose = parseTime(own.getCloseTime(), close);
                    if (ownOpen.isBefore(open)) open = ownOpen;
                    if (ownClose.isAfter(close)) close = ownClose;
                }
            }
            if (business != null && business.isClosed() && resources.isEmpty()) return out;
        }
        boolean hasBreak = breakStart != null && breakEnd != null && breakStart.isBefore(breakEnd);

        LocalTime t = open;
        while (!t.plusMinutes(duration).isAfter(close)) {
            if (hasBreak && t.isBefore(breakEnd) && t.plusMinutes(duration).isAfter(breakStart)) {
                t = t.plusMinutes(step);
                continue;
            }
            Instant start = LocalDateTime.of(date, t).atZone(ZONE).toInstant();
            Instant end = start.plusSeconds(duration * 60L);
            Instant blockedUntil = end.plusSeconds(buffer * 60L);
            if (!availability.isTooSoon(start, now)
                    && !overlapsBlackout(blackouts, resourceId, start, blockedUntil)) {
                int capacity = capacityAt(tenant, date, start, blockedUntil, effectivePlan,
                        resourceId, branchId, resources);
                int occupied = occupancy(held, busy, start, blockedUntil, branchId, resourceId, null, now);
                if (capacity > 0 && occupied < capacity) {
                    out.add(new SlotInfo(start, end, capacity, occupied, duration));
                }
            }
            t = t.plusMinutes(step);
        }
        return out;
    }

    public Instant resolveRealSlot(Tenant tenant, String preferredDate, String preferredTime,
                                   Long serviceId, Long resourceId) {
        return resolveRealSlot(tenant, preferredDate, preferredTime, serviceId, resourceId, null, null);
    }

    public Instant resolveRealSlot(Tenant tenant, String preferredDate, String preferredTime,
                                   Long serviceId, Long resourceId, Long branchId, DurationPlan plan) {
        if (!enabled(tenant)) return null;
        DurationPlan effectivePlan = plan != null ? plan : durationPlanForService(tenant, serviceId);
        if (!effectivePlan.known) return null;
        BookingAvailabilityService.ParsedHint parsed =
                availability.parseDetail(preferredDate, preferredTime, LocalDate.now(ZONE));
        LocalDateTime hint = parsed == null ? null : parsed.dateTime;
        if (parsed != null && parsed.explicitDate) {
            if (hint.toLocalDate().isBefore(LocalDate.now(ZONE))) return null;
            List<Instant> daySlots = availableSlots(tenant, hint.toLocalDate(), serviceId, resourceId, branchId, effectivePlan);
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
            List<Instant> slots = availableSlots(tenant, date, serviceId, resourceId, branchId, effectivePlan);
            for (Instant s : slots) {
                if (d == 0 && prefer != null
                        && s.atZone(ZONE).toLocalTime().isBefore(prefer)) continue;
                return s;
            }
        }
        return null;
    }

    @Transactional
    public boolean holdSlot(Tenant tenant, BookingRequest booking, Instant start,
                            Long serviceId, Long resourceId) {
        return holdSlot(tenant, booking, start, serviceId, resourceId, booking.getBranchId(), null, false);
    }

    /**
     * Hold/auto-book under a per-tenant DB lock. Capacity is rechecked inside
     * the lock, so two simultaneous requests cannot take the last place.
     * Team override bypasses capacity/rest/Google checks explicitly.
     */
    @Transactional
    public boolean holdSlot(Tenant tenant, BookingRequest booking, Instant start,
                            Long serviceId, Long resourceId, Long branchId,
                            DurationPlan plan, boolean teamOverride) {
        if (start == null) return false;
        lockTenant(tenant);
        DurationPlan effectivePlan = plan != null ? plan : durationPlanForService(tenant, serviceId);
        if (!effectivePlan.known && !teamOverride) return false;
        int duration = effectivePlan.known ? effectivePlan.durationMinutes : slotMinutes(tenant);
        int buffer = effectivePlan.known ? effectivePlan.bufferMinutes : bufferMinutes(tenant);
        Instant end = start.plusSeconds(duration * 60L);
        Instant blockedUntil = end.plusSeconds(buffer * 60L);
        if (!teamOverride && !isFree(tenant, start, blockedUntil, resourceId, booking.getId(),
                branchId, effectivePlan)) {
            return false;
        }
        booking.setSlotStart(start);
        booking.setSlotEnd(end);
        booking.setDurationMinutes(Integer.valueOf(duration));
        booking.setServiceId(serviceId != null ? serviceId : effectivePlan.firstServiceId());
        booking.setServiceIds(effectivePlan.serviceIdsCsv());
        if (branchId != null) booking.setBranchId(branchId);
        booking.setTeamOverride(Boolean.valueOf(teamOverride));
        booking.setResourceId(resourceId != null ? resourceId
                : firstFreeResource(tenant, start, blockedUntil, booking.getId(), branchId, effectivePlan));
        booking.setHoldExpiresAt(Instant.now().plusSeconds(holdHours(tenant) * 3600L));
        return true;
    }

    private void lockTenant(Tenant tenant) {
        if (tenantRepo != null && tenant != null && tenant.getId() != null) {
            tenantRepo.findByIdForUpdate(tenant.getId());
        }
    }

    public boolean isFree(Tenant tenant, Instant start, Instant blockedUntil, Long resourceId, Long excludeBookingId) {
        return isFree(tenant, start, blockedUntil, resourceId, excludeBookingId, null, null);
    }

    public boolean isFree(Tenant tenant, Instant start, Instant blockedUntil, Long resourceId,
                          Long excludeBookingId, Long branchId, DurationPlan plan) {
        if (overlapsBlackout(blackoutRepo.findByTenantIdOrderByStartAtAsc(tenant.getId()),
                resourceId, start, blockedUntil)) return false;
        List<BookingRequest> held = heldBookings(tenant, start.minusSeconds(86400), blockedUntil);
        List<GoogleBusyBlock> busy = busyRepo.findByTenantIdAndEndAtAfterAndStartAtBefore(
                tenant.getId(), start, blockedUntil);
        DurationPlan effectivePlan = plan != null ? plan : durationPlan(tenant, null);
        int capacity = capacityAt(tenant, start.atZone(ZONE).toLocalDate(), start, blockedUntil,
                effectivePlan, resourceId, branchId, activeResources(tenant, branchId));
        int occupied = occupancy(held, busy, start, blockedUntil, branchId, resourceId,
                excludeBookingId, Instant.now());
        return capacity > 0 && occupied < capacity;
    }

    /** Effective capacity at one date/time. Public for UI warnings/tests. */
    public int capacityAt(Tenant tenant, LocalDate date, Instant start, Instant blockedUntil,
                          DurationPlan plan, Long resourceId, Long branchId) {
        return capacityAt(tenant, date, start, blockedUntil, plan, resourceId, branchId,
                activeResources(tenant, branchId));
    }

    private int capacityAt(Tenant tenant, LocalDate date, Instant start, Instant blockedUntil,
                           DurationPlan plan, Long resourceId, Long branchId,
                           List<BookingResource> resources) {
        if (resourceId != null) {
            BookingResource resource = null;
            for (BookingResource r : resources) if (resourceId.equals(r.getId())) resource = r;
            if (resource == null || !resourceAvailable(tenant, resource, date, start, blockedUntil, plan)) return 0;
            return 1;
        }
        Integer dateOverride = dateOverrideCapacity(tenant, date, branchId, plan);
        if (dateOverride != null) return Math.max(0, dateOverride.intValue());

        Integer configured = null;
        if (plan != null) {
            for (BookingServiceItem s : plan.services) {
                Integer c = positive(s.getCapacityPerSlot());
                if (c != null) configured = configured == null ? c : Integer.valueOf(Math.min(configured.intValue(), c.intValue()));
            }
        }
        if (configured == null && branchId != null && branchRepo != null) {
            Branch branch = branchRepo.findById(branchId).orElse(null);
            if (branch != null && tenant.getId().equals(branch.getTenantId())) {
                configured = positive(branch.getBookingCapacityPerSlot());
            }
        }
        if (configured == null) {
            WorkingHours business = hoursFor(tenant, date.getDayOfWeek().getValue(), null, branchId);
            if (business != null) configured = positive(business.getCapacityPerSlot());
        }
        if (configured == null) configured = positive(tenant.getCalendarCapacityPerSlot());

        if (!resources.isEmpty()) {
            int roster = 0;
            for (BookingResource r : resources) {
                if (resourceAvailable(tenant, r, date, start, blockedUntil, plan)) roster++;
            }
            if (roster == 0) return 0;
            return configured == null ? roster : Math.min(configured.intValue(), roster);
        }
        return configured == null ? 1 : configured.intValue();
    }

    private Integer dateOverrideCapacity(Tenant tenant, LocalDate date, Long branchId, DurationPlan plan) {
        if (capacityOverrideRepo == null) return null;
        Set<Long> serviceIds = new HashSet<Long>();
        if (plan != null) for (BookingServiceItem s : plan.services) if (s.getId() != null) serviceIds.add(s.getId());
        CalendarCapacityOverride best = null;
        int bestScore = -1;
        for (CalendarCapacityOverride row : capacityOverrideRepo
                .findByTenantIdAndOverrideDateOrderByIdAsc(tenant.getId(), date)) {
            if (row.getBranchId() != null && !row.getBranchId().equals(branchId)) continue;
            if (row.getServiceId() != null && !serviceIds.contains(row.getServiceId())) continue;
            int score = (row.getBranchId() != null ? 1 : 0) + (row.getServiceId() != null ? 2 : 0);
            if (score >= bestScore) { best = row; bestScore = score; }
        }
        return best == null ? null : Integer.valueOf(Math.max(0, best.getCapacity()));
    }

    public List<BookingResource> activeResources(Tenant tenant, Long branchId) {
        List<BookingResource> out = new ArrayList<BookingResource>();
        for (BookingResource r : resourceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (!r.isActive()) continue;
            if (branchId != null && r.getBranchId() != null && !branchId.equals(r.getBranchId())) continue;
            out.add(r);
        }
        return out;
    }

    /** Roster availability: shift override/leave, weekly hours, break, blackout, skills. */
    public boolean resourceAvailable(Tenant tenant, BookingResource resource, LocalDate date,
                                     Instant start, Instant blockedUntil, DurationPlan plan) {
        if (resource == null || !resource.isActive()) return false;
        if (plan != null && !plan.services.isEmpty() && resource.getServiceIds() != null
                && !resource.getServiceIds().trim().isEmpty()) {
            Set<Long> skills = parseIds(resource.getServiceIds());
            for (BookingServiceItem s : plan.services) {
                if (s.getId() != null && !skills.contains(s.getId())) return false;
            }
        }
        if (overlapsBlackout(blackoutRepo.findByTenantIdOrderByStartAtAsc(tenant.getId()),
                resource.getId(), start, blockedUntil)) return false;

        StaffShiftOverride shift = shiftOverride(tenant, resource.getId(), date);
        LocalTime startTime = start.atZone(ZONE).toLocalTime();
        LocalTime endTime = blockedUntil.atZone(ZONE).toLocalTime();
        boolean crossesMidnight = !blockedUntil.atZone(ZONE).toLocalDate().equals(date);
        if (shift != null) {
            if (shift.isClosed()) return false;
            return withinShift(startTime, endTime, crossesMidnight,
                    shift.getOpenTime(), shift.getCloseTime(),
                    shift.getBreakStartTime(), shift.getBreakEndTime());
        }
        WorkingHours own = hoursFor(tenant, date.getDayOfWeek().getValue(), resource.getId(), resource.getBranchId());
        if (own == null || own.isClosed()) return false;
        return withinShift(startTime, endTime, crossesMidnight,
                own.getOpenTime(), own.getCloseTime(), own.getBreakStartTime(), own.getBreakEndTime());
    }

    private boolean withinShift(LocalTime start, LocalTime end, boolean crossesMidnight,
                                String openText, String closeText, String breakStartText, String breakEndText) {
        LocalTime open = parseTime(openText, LocalTime.of(10, 0));
        LocalTime close = parseTime(closeText, LocalTime.of(18, 0));
        if (start.isBefore(open) || crossesMidnight || end.isAfter(close)) return false;
        LocalTime breakStart = parseTimeOrNull(breakStartText);
        LocalTime breakEnd = parseTimeOrNull(breakEndText);
        return breakStart == null || breakEnd == null || !breakStart.isBefore(breakEnd)
                || !(start.isBefore(breakEnd) && end.isAfter(breakStart));
    }

    private StaffShiftOverride shiftOverride(Tenant tenant, Long resourceId, LocalDate date) {
        if (shiftOverrideRepo == null) return null;
        StaffShiftOverride found = null;
        for (StaffShiftOverride row : shiftOverrideRepo
                .findByTenantIdAndShiftDateOrderByResourceIdAsc(tenant.getId(), date)) {
            if (resourceId.equals(row.getResourceId())) found = row;
        }
        return found;
    }

    private List<BookingRequest> heldBookings(Tenant tenant, Instant from, Instant to) {
        return bookingRepo.findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                tenant.getId(),
                Arrays.asList(BookingRequest.CONFIRMED, BookingRequest.SENT_TO_RECEPTIONIST), from, to);
    }

    /**
     * Occupancy = Antcore confirmed + unexpired pending holds + Google busy.
     * A Google interval matching an Antcore confirmed booking already pushed
     * to Google is counted once, not twice.
     */
    int occupancy(List<BookingRequest> held, List<GoogleBusyBlock> busy, Instant start, Instant blockedUntil,
                  Long branchId, Long resourceId, Long excludeId, Instant now) {
        List<BookingRequest> counted = new ArrayList<BookingRequest>();
        for (BookingRequest b : held) {
            if (excludeId != null && excludeId.equals(b.getId())) continue;
            if (b.getSlotStart() == null) continue;
            if (BookingRequest.SENT_TO_RECEPTIONIST.equals(b.getStatus())
                    && b.getHoldExpiresAt() != null && b.getHoldExpiresAt().isBefore(now)) continue;
            if (branchId != null && b.getBranchId() != null && !branchId.equals(b.getBranchId())) continue;
            if (resourceId != null && b.getResourceId() != null && !resourceId.equals(b.getResourceId())) continue;
            Instant otherEnd = b.getSlotEnd() != null ? b.getSlotEnd()
                    : b.getSlotStart().plusSeconds(30 * 60L);
            if (b.getSlotStart().isBefore(blockedUntil) && start.isBefore(otherEnd)) counted.add(b);
        }
        int google = 0;
        Set<Long> matchedBookings = new HashSet<Long>();
        for (GoogleBusyBlock block : busy) {
            if (!(block.getStartAt().isBefore(blockedUntil) && start.isBefore(block.getEndAt()))) continue;
            google++;
            for (BookingRequest b : counted) {
                if (b.getId() == null || matchedBookings.contains(b.getId())) continue;
                if (!BookingRequest.CONFIRMED.equals(b.getStatus())) continue;
                if (b.getGoogleEventId() == null || b.getGoogleEventId().trim().isEmpty()) continue;
                Instant otherEnd = b.getSlotEnd() != null ? b.getSlotEnd()
                        : b.getSlotStart().plusSeconds(30 * 60L);
                if (b.getSlotStart().isBefore(block.getEndAt()) && block.getStartAt().isBefore(otherEnd)) {
                    matchedBookings.add(b.getId());
                    google--;
                    break;
                }
            }
        }
        return counted.size() + google;
    }

    private Long firstFreeResource(Tenant tenant, Instant start, Instant blockedUntil, Long excludeId,
                                   Long branchId, DurationPlan plan) {
        LocalDate date = start.atZone(ZONE).toLocalDate();
        List<BookingRequest> held = heldBookings(tenant, start.minusSeconds(86400), blockedUntil);
        for (BookingResource r : activeResources(tenant, branchId)) {
            if (!resourceAvailable(tenant, r, date, start, blockedUntil, plan)) continue;
            boolean taken = false;
            for (BookingRequest b : held) {
                if (excludeId != null && excludeId.equals(b.getId())) continue;
                if (!r.getId().equals(b.getResourceId())) continue;
                if (BookingRequest.SENT_TO_RECEPTIONIST.equals(b.getStatus())
                        && b.getHoldExpiresAt() != null && b.getHoldExpiresAt().isBefore(Instant.now())) continue;
                Instant otherEnd = b.getSlotEnd() != null ? b.getSlotEnd()
                        : b.getSlotStart().plusSeconds(30 * 60L);
                if (b.getSlotStart() != null && b.getSlotStart().isBefore(blockedUntil)
                        && start.isBefore(otherEnd)) { taken = true; break; }
            }
            if (!taken) return r.getId();
        }
        return null;
    }

    private WorkingHours hoursFor(Tenant tenant, int dow, Long resourceId, Long branchId) {
        WorkingHours business = null;
        WorkingHours branchBusiness = null;
        for (WorkingHours h : hoursRepo.findByTenantIdOrderByDayOfWeekAsc(tenant.getId())) {
            if (h.getDayOfWeek() != dow) continue;
            if (resourceId != null && resourceId.equals(h.getResourceId())) return h;
            if (h.getResourceId() == null) {
                if (branchId != null && branchId.equals(h.getBranchId())) branchBusiness = h;
                else if (h.getBranchId() == null) business = h;
            }
        }
        if (resourceId != null) return business;
        return branchBusiness != null ? branchBusiness : business;
    }

    private boolean overlapsBlackout(List<CalendarBlackout> blackouts, Long resourceId, Instant start, Instant end) {
        for (CalendarBlackout b : blackouts) {
            if (resourceId != null && b.getResourceId() != null && !resourceId.equals(b.getResourceId())) continue;
            if (b.getStartAt().isBefore(end) && start.isBefore(b.getEndAt())) return true;
        }
        return false;
    }

    static Set<Long> parseIds(String csv) {
        Set<Long> out = new HashSet<Long>();
        if (csv == null) return out;
        for (String part : csv.split(",")) {
            try { out.add(Long.valueOf(part.trim())); } catch (Exception ignored) { }
        }
        return out;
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
