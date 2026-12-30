package com.clinicbot.controller;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.BookingResource;
import com.clinicbot.domain.BookingServiceItem;
import com.clinicbot.domain.CalendarBlackout;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WorkingHours;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.BookingResourceRepository;
import com.clinicbot.repository.BookingServiceItemRepository;
import com.clinicbot.repository.CalendarBlackoutRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WorkingHoursRepository;
import com.clinicbot.service.BookingCalendarService;
import com.clinicbot.service.ConversationService;
import com.clinicbot.service.GoogleCalendarService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Internal booking calendar + Google Calendar sync settings and actions. */
@RestController
@RequestMapping("/api/calendar")
public class CalendarController {

    private final PortalAuthService portalAuthService;
    private final BookingCalendarService calendar;
    private final GoogleCalendarService google;
    private final ConversationService conversationService;
    private final TenantRepository tenantRepository;
    private final BookingServiceItemRepository serviceRepo;
    private final BookingResourceRepository resourceRepo;
    private final WorkingHoursRepository hoursRepo;
    private final CalendarBlackoutRepository blackoutRepo;
    private final BookingRequestRepository bookingRepo;
    private com.clinicbot.service.BookingExpiryService bookingExpiryService;
    private com.clinicbot.service.CustomerPaymentService customerPayments;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCustomerPayments(com.clinicbot.service.CustomerPaymentService customerPayments) {
        this.customerPayments = customerPayments;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBookingExpiryService(com.clinicbot.service.BookingExpiryService bookingExpiryService) {
        this.bookingExpiryService = bookingExpiryService;
    }

    public CalendarController(PortalAuthService portalAuthService, BookingCalendarService calendar,
                              GoogleCalendarService google, ConversationService conversationService,
                              TenantRepository tenantRepository, BookingServiceItemRepository serviceRepo,
                              BookingResourceRepository resourceRepo, WorkingHoursRepository hoursRepo,
                              CalendarBlackoutRepository blackoutRepo, BookingRequestRepository bookingRepo) {
        this.portalAuthService = portalAuthService;
        this.calendar = calendar;
        this.google = google;
        this.conversationService = conversationService;
        this.tenantRepository = tenantRepository;
        this.serviceRepo = serviceRepo;
        this.resourceRepo = resourceRepo;
        this.hoursRepo = hoursRepo;
        this.blackoutRepo = blackoutRepo;
        this.bookingRepo = bookingRepo;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> overview(@RequestHeader(value = "Authorization", required = false) String auth,
                                        @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        calendar.ensureDefaults(tenant);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("enabled", calendar.enabled(tenant));
        out.put("slotMinutes", calendar.slotMinutes(tenant));
        out.put("bufferMinutes", calendar.bufferMinutes(tenant));
        out.put("reminderHours", calendar.reminderHours(tenant));
        out.put("holdHours", calendar.holdHours(tenant));
        out.put("autoConfirm", tenant.isBookingAutoConfirm());
        List<Map<String, Object>> services = new ArrayList<Map<String, Object>>();
        for (BookingServiceItem s : serviceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) services.add(serviceView(s));
        out.put("services", services);
        List<Map<String, Object>> resources = new ArrayList<Map<String, Object>>();
        for (BookingResource r : resourceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) resources.add(resourceView(r));
        out.put("resources", resources);
        List<Map<String, Object>> hours = new ArrayList<Map<String, Object>>();
        for (WorkingHours h : hoursRepo.findByTenantIdOrderByDayOfWeekAsc(tenant.getId())) hours.add(hoursView(h));
        out.put("hours", hours);
        List<Map<String, Object>> blackouts = new ArrayList<Map<String, Object>>();
        for (CalendarBlackout b : blackoutRepo.findByTenantIdOrderByStartAtAsc(tenant.getId())) blackouts.add(blackoutView(b));
        out.put("blackouts", blackouts);
        out.put("google", googleView(tenant));
        return out;
    }

    @PutMapping("/{tenantCode}/settings")
    public Map<String, Object> settings(@RequestHeader(value = "Authorization", required = false) String auth,
                                        @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        if (body.containsKey("enabled")) tenant.setCalendarEnabled(bool(body.get("enabled")));
        if (body.containsKey("slotMinutes")) tenant.setCalendarSlotMinutes(clamp(intVal(body.get("slotMinutes"), 30), 5, 240));
        if (body.containsKey("bufferMinutes")) tenant.setCalendarBufferMinutes(clamp(intVal(body.get("bufferMinutes"), 0), 0, 240));
        if (body.containsKey("reminderHours")) tenant.setCalendarReminderHours(clamp(intVal(body.get("reminderHours"), 24), 1, 168));
        if (body.containsKey("holdHours")) tenant.setCalendarHoldHours(clamp(intVal(body.get("holdHours"), 24), 1, 168));
        if (body.containsKey("autoConfirm")) tenant.setBookingAutoConfirm(bool(body.get("autoConfirm")));
        tenantRepository.save(tenant);
        calendar.ensureDefaults(tenant);
        return overview(auth, tenantCode);
    }

    @PostMapping("/{tenantCode}/services")
    public Map<String, Object> saveService(@RequestHeader(value = "Authorization", required = false) String auth,
                                           @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        BookingServiceItem s = body.get("id") == null ? new BookingServiceItem()
                : serviceRepo.findById(longVal(body.get("id"))).orElse(new BookingServiceItem());
        if (s.getTenantId() != null && !s.getTenantId().equals(tenant.getId())) throw new IllegalArgumentException("Service not found.");
        s.setTenantId(tenant.getId());
        s.setName(text(body.get("name"), "Service"));
        s.setDurationMinutes(clamp(intVal(body.get("durationMinutes"), 60), 5, 720));
        s.setBufferMinutes(clamp(intVal(body.get("bufferMinutes"), 0), 0, 240));
        s.setActive(body.get("active") == null || bool(body.get("active")));
        if (body.containsKey("priceRm")) {
            Object raw = body.get("priceRm");
            if (raw == null || String.valueOf(raw).trim().isEmpty()) s.setPriceSen(null);
            else {
                double rmVal = Double.parseDouble(String.valueOf(raw).trim());
                if (rmVal < 0) throw new IllegalArgumentException("Service price cannot be negative.");
                s.setPriceSen(rmVal == 0 ? null : Long.valueOf(Math.round(rmVal * 100.0d)));
            }
        }
        return serviceView(serviceRepo.save(s));
    }

    @DeleteMapping("/{tenantCode}/services/{id}")
    public Map<String, Object> deleteService(@RequestHeader(value = "Authorization", required = false) String auth,
                                             @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        BookingServiceItem s = serviceRepo.findById(id).orElse(null);
        if (s != null && tenant.getId().equals(s.getTenantId())) serviceRepo.delete(s);
        return ok();
    }

    @PostMapping("/{tenantCode}/resources")
    public Map<String, Object> saveResource(@RequestHeader(value = "Authorization", required = false) String auth,
                                            @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        BookingResource r = body.get("id") == null ? new BookingResource()
                : resourceRepo.findById(longVal(body.get("id"))).orElse(new BookingResource());
        if (r.getTenantId() != null && !r.getTenantId().equals(tenant.getId())) throw new IllegalArgumentException("Resource not found.");
        r.setTenantId(tenant.getId());
        r.setName(text(body.get("name"), "Staff"));
        r.setKind(text(body.get("kind"), "staff"));
        r.setActive(body.get("active") == null || bool(body.get("active")));
        return resourceView(resourceRepo.save(r));
    }

    @DeleteMapping("/{tenantCode}/resources/{id}")
    public Map<String, Object> deleteResource(@RequestHeader(value = "Authorization", required = false) String auth,
                                              @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        BookingResource r = resourceRepo.findById(id).orElse(null);
        if (r != null && tenant.getId().equals(r.getTenantId())) resourceRepo.delete(r);
        return ok();
    }

    @PutMapping("/{tenantCode}/hours")
    public Map<String, Object> saveHours(@RequestHeader(value = "Authorization", required = false) String auth,
                                         @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Object rowsObj = body.get("hours");
        if (rowsObj instanceof List) {
            // Validate every row first so an invalid rest hour saves nothing.
            for (Object rowObj : (List<?>) rowsObj) {
                if (rowObj instanceof Map) validateHoursRow((Map<?, ?>) rowObj);
            }
            for (Object rowObj : (List<?>) rowsObj) {
                if (!(rowObj instanceof Map)) continue;
                Map<?, ?> row = (Map<?, ?>) rowObj;
                int dow = clamp(intVal(row.get("dayOfWeek"), 1), 1, 7);
                Long resourceId = row.get("resourceId") == null ? null : longVal(row.get("resourceId"));
                WorkingHours h = null;
                for (WorkingHours existing : hoursRepo.findByTenantIdOrderByDayOfWeekAsc(tenant.getId())) {
                    if (existing.getDayOfWeek() == dow
                            && (resourceId == null ? existing.getResourceId() == null
                            : resourceId.equals(existing.getResourceId()))) { h = existing; break; }
                }
                if (h == null) { h = new WorkingHours(); h.setTenantId(tenant.getId()); h.setDayOfWeek(dow); h.setResourceId(resourceId); }
                h.setOpenTime(text(row.get("openTime"), "10:00"));
                h.setCloseTime(text(row.get("closeTime"), "18:00"));
                // Rest hour: both empty = no break. Only touch when the client
                // sends the fields, so older clients cannot wipe a set break.
                if (row.containsKey("breakStartTime") || row.containsKey("breakEndTime")) {
                    String bs = text(row.get("breakStartTime"), "");
                    String be = text(row.get("breakEndTime"), "");
                    h.setBreakStartTime(bs.isEmpty() ? null : bs);
                    h.setBreakEndTime(be.isEmpty() ? null : be);
                }
                h.setClosed(bool(row.get("closed")));
                hoursRepo.save(h);
            }
        }
        return overview(auth, tenantCode);
    }

    @PostMapping("/{tenantCode}/blackouts")
    public Map<String, Object> addBlackout(@RequestHeader(value = "Authorization", required = false) String auth,
                                           @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        CalendarBlackout b = new CalendarBlackout();
        b.setTenantId(tenant.getId());
        b.setResourceId(body.get("resourceId") == null ? null : longVal(body.get("resourceId")));
        b.setStartAt(Instant.parse(text(body.get("startAt"), "")));
        b.setEndAt(Instant.parse(text(body.get("endAt"), "")));
        if (!b.getEndAt().isAfter(b.getStartAt())) throw new IllegalArgumentException("Blackout end must be after start.");
        b.setReason(text(body.get("reason"), ""));
        return blackoutView(blackoutRepo.save(b));
    }

    @DeleteMapping("/{tenantCode}/blackouts/{id}")
    public Map<String, Object> deleteBlackout(@RequestHeader(value = "Authorization", required = false) String auth,
                                              @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        CalendarBlackout b = blackoutRepo.findById(id).orElse(null);
        if (b != null && tenant.getId().equals(b.getTenantId())) blackoutRepo.delete(b);
        return ok();
    }

    @GetMapping("/{tenantCode}/slots")
    public Map<String, Object> slots(@RequestHeader(value = "Authorization", required = false) String auth,
                                     @PathVariable String tenantCode,
                                     @RequestParam String date,
                                     @RequestParam(required = false) Long serviceId,
                                     @RequestParam(required = false) Long resourceId) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        List<String> slots = new ArrayList<String>();
        for (Instant s : calendar.availableSlots(tenant, LocalDate.parse(date), serviceId, resourceId)) {
            slots.add(s.toString());
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("enabled", calendar.enabled(tenant));
        out.put("slots", slots);
        return out;
    }

    @GetMapping("/{tenantCode}/events")
    public Map<String, Object> events(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode,
                                      @RequestParam String from, @RequestParam String to) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        if (bookingExpiryService != null) {
            bookingExpiryService.expireStale(tenant.getId(), Instant.now());
        }
        List<BookingRequest> rows = bookingRepo
                .findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                        tenant.getId(),
                        Arrays.asList(BookingRequest.CONFIRMED, BookingRequest.SENT_TO_RECEPTIONIST),
                        Instant.parse(from), Instant.parse(to));
        Map<Long, String> serviceNames = new LinkedHashMap<Long, String>();
        for (BookingServiceItem s : serviceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) serviceNames.put(s.getId(), s.getName());
        Map<Long, String> resourceNames = new LinkedHashMap<Long, String>();
        for (BookingResource r : resourceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) resourceNames.put(r.getId(), r.getName());
        List<Map<String, Object>> events = new ArrayList<Map<String, Object>>();
        for (BookingRequest b : rows) events.add(eventView(b, serviceNames, resourceNames));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("events", events);
        return out;
    }

    /** Team-created booking: confirmed immediately (staff action), pushed to Google. */
    @PostMapping("/{tenantCode}/bookings")
    public Map<String, Object> createBooking(@RequestHeader(value = "Authorization", required = false) String auth,
                                             @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Instant start = Instant.parse(text(body.get("startAt"), ""));
        Long serviceId = body.get("serviceId") == null ? null : longVal(body.get("serviceId"));
        Long resourceId = body.get("resourceId") == null ? null : longVal(body.get("resourceId"));
        BookingRequest b = new BookingRequest();
        b.setTenantId(tenant.getId());
        b.setWaUser(text(body.get("phone"), "walk-in"));
        b.setName(text(body.get("name"), ""));
        b.setPhone(text(body.get("phone"), ""));
        b.setTreatment(text(body.get("treatment"), ""));
        b.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
        if (!calendar.holdSlot(tenant, b, start, serviceId, resourceId)) {
            throw new IllegalArgumentException("That slot is no longer available.");
        }
        b.setStatus(BookingRequest.CONFIRMED);
        b.setHoldExpiresAt(null);
        b.setSentAt(Instant.now());
        b = bookingRepo.save(b);
        google.pushEvent(tenant, b);
        bookingRepo.save(b);
        return eventView(b, null, null);
    }

    @PostMapping("/{tenantCode}/bookings/{id}/confirm")
    public Map<String, Object> confirm(@RequestHeader(value = "Authorization", required = false) String auth,
                                       @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        BookingRequest b = conversationService.confirmByTeam(tenant, id);
        // Deposit rule: send the deposit link in the customer's chat after confirm.
        if (customerPayments != null) {
            try {
                String depositText = customerPayments.onBookingConfirmed(tenant, b);
                if (depositText != null && !depositText.trim().isEmpty()) {
                    conversationService.staffReply(tenant, b.getWaUser(), depositText, false);
                }
            } catch (RuntimeException ex) {
                org.slf4j.LoggerFactory.getLogger(CalendarController.class)
                        .warn("Deposit on calendar confirm failed booking {}: {}", id, ex.getMessage());
            }
        }
        return eventView(b, null, null);
    }

    @PostMapping("/{tenantCode}/bookings/{id}/cancel")
    public Map<String, Object> cancel(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        BookingRequest b = ownBooking(tenant, id);
        google.deleteEvent(tenant, b);
        b.setStatus(BookingRequest.CANCELLED);
        b.setCancelledAt(Instant.now());
        b.setHoldExpiresAt(null);
        BookingRequest saved = bookingRepo.save(b);
        // Deposit policy: >24h auto-refund (rule on), inside 24h forfeit.
        if (customerPayments != null) {
            try {
                customerPayments.onBookingCancelled(tenant, saved);
            } catch (RuntimeException ex) {
                org.slf4j.LoggerFactory.getLogger(CalendarController.class)
                        .warn("Deposit on cancel failed booking {}: {}", id, ex.getMessage());
            }
        }
        return eventView(saved, null, null);
    }

    @PostMapping("/{tenantCode}/bookings/{id}/reschedule")
    public Map<String, Object> reschedule(@RequestHeader(value = "Authorization", required = false) String auth,
                                          @PathVariable String tenantCode, @PathVariable Long id,
                                          @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        BookingRequest b = ownBooking(tenant, id);
        Instant start = Instant.parse(text(body.get("startAt"), ""));
        Long serviceId = body.get("serviceId") == null ? b.getServiceId() : longVal(body.get("serviceId"));
        Long resourceId = body.get("resourceId") == null ? b.getResourceId() : longVal(body.get("resourceId"));
        Instant oldStart = b.getSlotStart(); Instant oldEnd = b.getSlotEnd();
        if (!calendar.holdSlot(tenant, b, start, serviceId, resourceId)) {
            b.setSlotStart(oldStart); b.setSlotEnd(oldEnd);
            throw new IllegalArgumentException("That slot is no longer available.");
        }
        // Explicit reschedule: preferred date/time follow the new slot so a
        // later confirm never "repairs" it back to the customer's first ask.
        java.time.ZonedDateTime zoned = start.atZone(java.time.ZoneId.of("Asia/Kuala_Lumpur"));
        b.setPreferredDate(zoned.toLocalDate().toString());
        b.setPreferredTime(zoned.toLocalTime().toString());
        b.setRemindedAt(null);
        if (BookingRequest.CONFIRMED.equals(b.getStatus())) {
            b.setHoldExpiresAt(null);
            b = bookingRepo.save(b);
            google.pushEvent(tenant, b);
            bookingRepo.save(b);
        } else {
            b = bookingRepo.save(b);
        }
        return eventView(b, null, null);
    }

    @GetMapping("/{tenantCode}/google/connect")
    public Map<String, Object> googleConnect(@RequestHeader(value = "Authorization", required = false) String auth,
                                             @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> out = googleView(tenant);
        out.put("url", google.buildAuthUrl(tenant));
        return out;
    }

    @PostMapping("/{tenantCode}/google/disconnect")
    public Map<String, Object> googleDisconnect(@RequestHeader(value = "Authorization", required = false) String auth,
                                                @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        google.disconnect(tenant);
        return googleView(tenant);
    }

    @PostMapping("/{tenantCode}/google/sync")
    public Map<String, Object> googleSync(@RequestHeader(value = "Authorization", required = false) String auth,
                                          @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> out = googleView(tenant);
        if (google.configured() && google.connected(tenant) && !google.needsReconnect(tenant)) {
            try {
                out.put("busyBlocks", google.pullBusy(tenant));
            } catch (Exception e) {
                // pullBusy failures are recorded as a friendly syncError by the
                // service; never return the raw exception message to the UI.
                out.put("error", google.friendlySyncError(tenant));
            }
            out.putAll(googleView(tenant));
        }
        return out;
    }

    private BookingRequest ownBooking(Tenant tenant, Long id) {
        BookingRequest b = bookingRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Booking not found."));
        if (!tenant.getId().equals(b.getTenantId())) throw new IllegalArgumentException("Booking not found.");
        return b;
    }

    private Map<String, Object> googleView(Tenant tenant) {
        Map<String, Object> g = new LinkedHashMap<String, Object>();
        g.put("configured", google.configured());
        g.put("connected", google.connected(tenant));
        g.put("calendarId", tenant.getGcalCalendarId());
        g.put("connectedEmail", google.connected(tenant) ? tenant.getGcalEmail() : null);
        g.put("connectedName", google.connected(tenant) ? tenant.getGcalName() : null);
        g.put("lastSyncAt", tenant.getGcalLastSyncAt() == null ? null : tenant.getGcalLastSyncAt().toString());
        g.put("needsReconnect", Boolean.valueOf(google.needsReconnect(tenant)));
        g.put("syncError", google.friendlySyncError(tenant));
        if (!google.configured()) {
            g.put("note", "Google Calendar is not configured on the server yet. Set GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET in the server .env, and add the redirect URI /api/oauth/google/callback in Google Cloud Console.");
        }
        return g;
    }

    private Map<String, Object> serviceView(BookingServiceItem s) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", s.getId()); m.put("name", s.getName());
        m.put("durationMinutes", s.getDurationMinutes()); m.put("bufferMinutes", s.getBufferMinutes());
        m.put("active", s.isActive());
        m.put("priceRm", s.getPriceSen() == null ? null : Double.valueOf(s.getPriceSen().longValue() / 100.0d));
        return m;
    }

    private Map<String, Object> resourceView(BookingResource r) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", r.getId()); m.put("name", r.getName()); m.put("kind", r.getKind()); m.put("active", r.isActive());
        return m;
    }

    private Map<String, Object> hoursView(WorkingHours h) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", h.getId()); m.put("resourceId", h.getResourceId()); m.put("dayOfWeek", h.getDayOfWeek());
        m.put("openTime", h.getOpenTime()); m.put("closeTime", h.getCloseTime()); m.put("closed", h.isClosed());
        m.put("breakStartTime", h.getBreakStartTime()); m.put("breakEndTime", h.getBreakEndTime());
        return m;
    }

    private Map<String, Object> blackoutView(CalendarBlackout b) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", b.getId()); m.put("resourceId", b.getResourceId());
        m.put("startAt", b.getStartAt().toString()); m.put("endAt", b.getEndAt().toString());
        m.put("reason", b.getReason());
        return m;
    }

    private Map<String, Object> eventView(BookingRequest b, Map<Long, String> serviceNames, Map<Long, String> resourceNames) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", b.getId());
        m.put("name", b.getName());
        m.put("phone", b.getPhone());
        m.put("treatment", b.getTreatment());
        m.put("status", b.getStatus());
        m.put("startAt", b.getSlotStart() == null ? null : b.getSlotStart().toString());
        m.put("endAt", b.getSlotEnd() == null ? null : b.getSlotEnd().toString());
        m.put("serviceId", b.getServiceId());
        m.put("resourceId", b.getResourceId());
        m.put("serviceName", serviceNames == null || b.getServiceId() == null ? null : serviceNames.get(b.getServiceId()));
        m.put("resourceName", resourceNames == null || b.getResourceId() == null ? null : resourceNames.get(b.getResourceId()));
        m.put("holdExpiresAt", b.getHoldExpiresAt() == null ? null : b.getHoldExpiresAt().toString());
        m.put("googleEventId", b.getGoogleEventId());
        m.put("preferredDate", b.getPreferredDate());
        m.put("preferredTime", b.getPreferredTime());
        return m;
    }

    private Map<String, Object> ok() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("ok", true);
        return m;
    }

    private static java.time.LocalTime parseClock(String s, String label) {
        try {
            String[] p = s.trim().split(":");
            return java.time.LocalTime.of(Integer.parseInt(p[0]), p.length > 1 ? Integer.parseInt(p[1]) : 0);
        } catch (Exception e) {
            throw new IllegalArgumentException(label + " must be a time like 13:00.");
        }
    }

    private static void validateHoursRow(Map<?, ?> row) {
        String[] dayNames = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
        int dow = clamp(intVal(row.get("dayOfWeek"), 1), 1, 7);
        String day = dayNames[dow - 1];
        java.time.LocalTime open = parseClock(text(row.get("openTime"), "10:00"), day + " open time");
        java.time.LocalTime close = parseClock(text(row.get("closeTime"), "18:00"), day + " close time");
        boolean closed = bool(row.get("closed"));
        if (!closed && !open.isBefore(close)) {
            throw new IllegalArgumentException(day + ": open time must be before close time.");
        }
        String bs = text(row.get("breakStartTime"), "");
        String be = text(row.get("breakEndTime"), "");
        if (bs.isEmpty() && be.isEmpty()) return;
        if (bs.isEmpty() || be.isEmpty()) {
            throw new IllegalArgumentException(day + ": rest hour needs both a start and an end, or leave both empty for no break.");
        }
        java.time.LocalTime breakStart = parseClock(bs, day + " rest start");
        java.time.LocalTime breakEnd = parseClock(be, day + " rest end");
        if (!breakStart.isBefore(breakEnd)) {
            throw new IllegalArgumentException(day + ": rest hour start must be before rest hour end.");
        }
        if (!closed && (breakStart.isBefore(open) || breakEnd.isAfter(close))) {
            throw new IllegalArgumentException(day + ": rest hour must be within working hours (" + open + "–" + close + ").");
        }
    }

    private static boolean bool(Object v) { return Boolean.TRUE.equals(v) || "true".equalsIgnoreCase(String.valueOf(v)); }
    private static String text(Object v, String dflt) { return v == null || String.valueOf(v).trim().isEmpty() ? dflt : String.valueOf(v).trim(); }
    private static int intVal(Object v, int dflt) {
        if (v instanceof Number) return ((Number) v).intValue();
        try { return Integer.parseInt(String.valueOf(v)); } catch (Exception e) { return dflt; }
    }
    private static Long longVal(Object v) {
        if (v instanceof Number) return ((Number) v).longValue();
        try { return Long.valueOf(String.valueOf(v)); } catch (Exception e) { return null; }
    }
    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
