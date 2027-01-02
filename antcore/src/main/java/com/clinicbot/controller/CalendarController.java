package com.clinicbot.controller;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.BookingResource;
import com.clinicbot.domain.BookingServiceItem;
import com.clinicbot.domain.Branch;
import com.clinicbot.domain.CalendarCapacityOverride;
import com.clinicbot.domain.StaffShiftOverride;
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
    private com.clinicbot.repository.BranchRepository branchRepo;
    private com.clinicbot.repository.CalendarCapacityOverrideRepository capacityOverrideRepo;
    private com.clinicbot.repository.StaffShiftOverrideRepository shiftOverrideRepo;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBranchRepo(com.clinicbot.repository.BranchRepository branchRepo) { this.branchRepo = branchRepo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCapacityOverrideRepo(com.clinicbot.repository.CalendarCapacityOverrideRepository repo) { this.capacityOverrideRepo = repo; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setShiftOverrideRepo(com.clinicbot.repository.StaffShiftOverrideRepository repo) { this.shiftOverrideRepo = repo; }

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
        out.put("bookingFlowMode", calendar.flowMode(tenant));
        out.put("capacityPerSlot", tenant.getCalendarCapacityPerSlot());
        List<Map<String, Object>> branches = new ArrayList<Map<String, Object>>();
        if (branchRepo != null) {
            for (Branch b : branchRepo.findByTenantIdOrderByDefaultBranchDescNameAsc(tenant.getId())) {
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("id", b.getId()); row.put("name", b.getName());
                row.put("active", b.isActive()); row.put("defaultBranch", b.isDefaultBranch());
                row.put("capacityPerSlot", b.getBookingCapacityPerSlot());
                branches.add(row);
            }
        }
        out.put("branches", branches);
        List<Map<String, Object>> capacityOverrides = new ArrayList<Map<String, Object>>();
        if (capacityOverrideRepo != null) {
            for (CalendarCapacityOverride row : capacityOverrideRepo
                    .findByTenantIdOrderByOverrideDateAscIdAsc(tenant.getId())) {
                if (!row.getOverrideDate().isBefore(LocalDate.now(BookingCalendarService.ZONE).minusDays(1))) {
                    capacityOverrides.add(capacityOverrideView(row));
                }
            }
        }
        out.put("capacityOverrides", capacityOverrides);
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
        if (body.containsKey("autoConfirm")) {
            tenant.setBookingAutoConfirm(bool(body.get("autoConfirm")));
            tenant.setBookingFlowMode(bool(body.get("autoConfirm"))
                    ? BookingCalendarService.FLOW_AUTO : BookingCalendarService.FLOW_TEAM);
        }
        if (body.containsKey("bookingFlowMode")) {
            String mode = text(body.get("bookingFlowMode"), BookingCalendarService.FLOW_AUTO);
            if (!BookingCalendarService.FLOW_AUTO.equals(mode)
                    && !BookingCalendarService.FLOW_TEAM.equals(mode)) {
                throw new IllegalArgumentException("Choose auto-book if available or team confirm first.");
            }
            tenant.setBookingFlowMode(mode);
            tenant.setBookingAutoConfirm(BookingCalendarService.FLOW_AUTO.equals(mode));
        }
        if (body.containsKey("capacityPerSlot")) {
            tenant.setCalendarCapacityPerSlot(nullableCapacity(body.get("capacityPerSlot")));
        }
        tenantRepository.save(tenant);
        if (body.get("branchCapacities") instanceof Map && branchRepo != null) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) body.get("branchCapacities")).entrySet()) {
                Long branchId = longVal(entry.getKey());
                if (branchId == null) continue;
                Branch branch = branchRepo.findById(branchId).orElse(null);
                if (branch != null && tenant.getId().equals(branch.getTenantId())) {
                    branch.setBookingCapacityPerSlot(nullableCapacity(entry.getValue()));
                    branchRepo.save(branch);
                }
            }
        }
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
        if (body.containsKey("capacityPerSlot")) s.setCapacityPerSlot(nullableCapacity(body.get("capacityPerSlot")));
        if (body.containsKey("branchId")) s.setBranchId(body.get("branchId") == null ? null : longVal(body.get("branchId")));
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
        if (body.containsKey("branchId")) r.setBranchId(body.get("branchId") == null ? null : longVal(body.get("branchId")));
        if (body.containsKey("serviceIds")) {
            Object raw = body.get("serviceIds");
            if (raw instanceof List) {
                StringBuilder csv = new StringBuilder();
                for (Object id : (List<?>) raw) {
                    if (csv.length() > 0) csv.append(',');
                    csv.append(longVal(id));
                }
                r.setServiceIds(csv.length() == 0 ? null : csv.toString());
            } else {
                String csv = text(raw, "");
                r.setServiceIds(csv.isEmpty() ? null : csv);
            }
        }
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
                Long branchId = row.get("branchId") == null ? null : longVal(row.get("branchId"));
                WorkingHours h = null;
                for (WorkingHours existing : hoursRepo.findByTenantIdOrderByDayOfWeekAsc(tenant.getId())) {
                    if (existing.getDayOfWeek() == dow
                            && (resourceId == null ? existing.getResourceId() == null
                            : resourceId.equals(existing.getResourceId()))
                            && (branchId == null ? existing.getBranchId() == null
                            : branchId.equals(existing.getBranchId()))) { h = existing; break; }
                }
                if (h == null) { h = new WorkingHours(); h.setTenantId(tenant.getId()); h.setDayOfWeek(dow); h.setResourceId(resourceId); h.setBranchId(branchId); }
                if (row.containsKey("capacityPerSlot")) h.setCapacityPerSlot(nullableCapacity(row.get("capacityPerSlot")));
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
                                     @RequestParam(required = false) Long resourceId,
                                     @RequestParam(required = false) Long branchId,
                                     @RequestParam(required = false) String treatment) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        BookingCalendarService.DurationPlan plan = treatment != null && !treatment.trim().isEmpty()
                ? calendar.durationPlan(tenant, treatment)
                : calendar.durationPlanForService(tenant, serviceId);
        List<String> slots = new ArrayList<String>();
        List<Map<String, Object>> details = new ArrayList<Map<String, Object>>();
        for (BookingCalendarService.SlotInfo slot : calendar.availableSlotDetails(
                tenant, LocalDate.parse(date), serviceId, resourceId, branchId, plan)) {
            slots.add(slot.start.toString());
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("start", slot.start.toString());
            row.put("end", slot.end.toString());
            row.put("capacity", slot.capacity);
            row.put("occupied", slot.occupied);
            row.put("remaining", slot.remaining);
            row.put("durationMinutes", slot.durationMinutes);
            details.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("enabled", calendar.enabled(tenant));
        out.put("slots", slots);
        out.put("slotDetails", details);
        out.put("durationKnown", plan.known);
        out.put("durationMinutes", plan.known ? plan.durationMinutes : null);
        out.put("bufferMinutes", plan.known ? plan.bufferMinutes : null);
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
        Long branchId = body.get("branchId") == null ? null : longVal(body.get("branchId"));
        boolean override = bool(body.get("overrideCapacity")) || bool(body.get("teamOverride"));
        BookingRequest b = new BookingRequest();
        b.setTenantId(tenant.getId());
        b.setBranchId(branchId);
        b.setWaUser(text(body.get("phone"), "walk-in"));
        b.setName(text(body.get("name"), ""));
        b.setPhone(text(body.get("phone"), ""));
        b.setTreatment(text(body.get("treatment"), ""));
        b.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
        BookingCalendarService.DurationPlan plan = serviceId != null
                ? calendar.durationPlanForService(tenant, serviceId)
                : calendar.durationPlan(tenant, b.getTreatment());
        if (!plan.known && !override) {
            throw new IllegalArgumentException("Treatment duration is not in the service menu. Add the service duration or tick team override.");
        }
        if (!calendar.holdSlot(tenant, b, start, serviceId, resourceId, branchId, plan, override)) {
            throw new IllegalArgumentException("That slot is full or unavailable. Tick team override to book anyway.");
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
        Long branchId = body.get("branchId") == null ? b.getBranchId() : longVal(body.get("branchId"));
        boolean override = bool(body.get("overrideCapacity")) || bool(body.get("teamOverride"));
        BookingCalendarService.DurationPlan plan = serviceId != null
                ? calendar.durationPlanForService(tenant, serviceId)
                : calendar.durationPlan(tenant, b.getTreatment());
        Instant oldStart = b.getSlotStart(); Instant oldEnd = b.getSlotEnd();
        if (!calendar.holdSlot(tenant, b, start, serviceId, resourceId, branchId, plan, override)) {
            b.setSlotStart(oldStart); b.setSlotEnd(oldEnd);
            throw new IllegalArgumentException("That slot is full or unavailable. Tick team override to move anyway.");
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

    /** Month pop-out summary: bookings plus free-capacity indicators per date. */
    @GetMapping("/{tenantCode}/month")
    public Map<String, Object> month(@RequestHeader(value = "Authorization", required = false) String auth,
                                     @PathVariable String tenantCode,
                                     @RequestParam String month,
                                     @RequestParam(required = false) Long serviceId,
                                     @RequestParam(required = false) Long branchId) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        java.time.YearMonth yearMonth = java.time.YearMonth.parse(month);
        LocalDate first = yearMonth.atDay(1);
        LocalDate next = yearMonth.plusMonths(1).atDay(1);
        Instant from = first.atStartOfDay(BookingCalendarService.ZONE).toInstant();
        Instant to = next.atStartOfDay(BookingCalendarService.ZONE).toInstant();
        List<BookingRequest> rows = bookingRepo
                .findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                        tenant.getId(),
                        Arrays.asList(BookingRequest.CONFIRMED, BookingRequest.SENT_TO_RECEPTIONIST), from, to);
        BookingCalendarService.DurationPlan plan = calendar.durationPlanForService(tenant, serviceId);
        List<Map<String, Object>> days = new ArrayList<Map<String, Object>>();
        for (int day = 1; day <= yearMonth.lengthOfMonth(); day++) {
            LocalDate date = yearMonth.atDay(day);
            int confirmed = 0;
            int pending = 0;
            for (BookingRequest row : rows) {
                if (row.getSlotStart() == null) continue;
                if (branchId != null && row.getBranchId() != null && !branchId.equals(row.getBranchId())) continue;
                if (!date.equals(row.getSlotStart().atZone(BookingCalendarService.ZONE).toLocalDate())) continue;
                if (BookingRequest.CONFIRMED.equals(row.getStatus())) confirmed++;
                else pending++;
            }
            List<BookingCalendarService.SlotInfo> free = calendar.enabled(tenant) && plan.known
                    ? calendar.availableSlotDetails(tenant, date, serviceId, null, branchId, plan)
                    : new ArrayList<BookingCalendarService.SlotInfo>();
            int maxRemaining = 0;
            int capacity = 0;
            for (BookingCalendarService.SlotInfo slot : free) {
                maxRemaining = Math.max(maxRemaining, slot.remaining);
                capacity = Math.max(capacity, slot.capacity);
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("date", date.toString());
            row.put("confirmed", confirmed);
            row.put("pending", pending);
            row.put("bookings", confirmed + pending);
            row.put("freeSlots", free.size());
            row.put("capacity", capacity);
            row.put("maxRemaining", maxRemaining);
            row.put("full", calendar.enabled(tenant) && free.isEmpty());
            days.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("month", yearMonth.toString());
        out.put("enabled", calendar.enabled(tenant));
        out.put("durationKnown", plan.known);
        out.put("days", days);
        return out;
    }

    @PostMapping("/{tenantCode}/capacity-overrides")
    public Map<String, Object> saveCapacityOverride(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        if (capacityOverrideRepo == null) throw new IllegalStateException("Capacity overrides unavailable.");
        CalendarCapacityOverride row = body.get("id") == null ? new CalendarCapacityOverride()
                : capacityOverrideRepo.findById(longVal(body.get("id"))).orElse(new CalendarCapacityOverride());
        if (row.getTenantId() != null && !row.getTenantId().equals(tenant.getId())) {
            throw new IllegalArgumentException("Capacity override not found.");
        }
        row.setTenantId(tenant.getId());
        row.setOverrideDate(LocalDate.parse(text(body.get("date"), "")));
        row.setCapacity(clamp(intVal(body.get("capacity"), 1), 0, 100));
        row.setBranchId(body.get("branchId") == null ? null : longVal(body.get("branchId")));
        row.setServiceId(body.get("serviceId") == null ? null : longVal(body.get("serviceId")));
        row.setNote(text(body.get("note"), ""));
        return capacityOverrideView(capacityOverrideRepo.save(row));
    }

    @DeleteMapping("/{tenantCode}/capacity-overrides/{id}")
    public Map<String, Object> deleteCapacityOverride(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        if (capacityOverrideRepo != null) {
            CalendarCapacityOverride row = capacityOverrideRepo.findById(id).orElse(null);
            if (row != null && tenant.getId().equals(row.getTenantId())) capacityOverrideRepo.delete(row);
        }
        return ok();
    }

    /** Staff roster organiser for one Mon-Sun week, with conflict warnings. */
    @GetMapping("/{tenantCode}/roster")
    public Map<String, Object> roster(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode,
                                      @RequestParam String weekStart,
                                      @RequestParam(required = false) Long branchId) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        LocalDate monday = LocalDate.parse(weekStart);
        monday = monday.minusDays(monday.getDayOfWeek().getValue() - 1L);
        LocalDate sunday = monday.plusDays(6);
        List<Map<String, Object>> shifts = new ArrayList<Map<String, Object>>();
        if (shiftOverrideRepo != null) {
            for (StaffShiftOverride row : shiftOverrideRepo
                    .findByTenantIdAndShiftDateBetweenOrderByShiftDateAscResourceIdAsc(tenant.getId(), monday, sunday)) {
                shifts.add(shiftView(row));
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("weekStart", monday.toString());
        out.put("weekEnd", sunday.toString());
        out.put("shifts", shifts);
        out.put("warnings", rosterWarnings(tenant, monday, branchId));
        List<Map<String, Object>> capacities = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < 7; i++) {
            LocalDate date = monday.plusDays(i);
            Instant noon = date.atTime(12, 0).atZone(BookingCalendarService.ZONE).toInstant();
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("date", date.toString());
            row.put("capacityAtNoon", calendar.capacityAt(tenant, date, noon,
                    noon.plusSeconds(1800), null, null, branchId));
            capacities.add(row);
        }
        out.put("capacities", capacities);
        return out;
    }

    @PostMapping("/{tenantCode}/roster/shifts")
    public Map<String, Object> saveShift(@RequestHeader(value = "Authorization", required = false) String auth,
                                         @PathVariable String tenantCode,
                                         @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        if (shiftOverrideRepo == null) throw new IllegalStateException("Roster unavailable.");
        Long resourceId = longVal(body.get("resourceId"));
        LocalDate date = LocalDate.parse(text(body.get("date"), ""));
        BookingResource resource = resourceId == null ? null : resourceRepo.findById(resourceId).orElse(null);
        if (resource == null || !tenant.getId().equals(resource.getTenantId())) {
            throw new IllegalArgumentException("Staff/room not found.");
        }
        StaffShiftOverride row = null;
        if (body.get("id") != null) row = shiftOverrideRepo.findById(longVal(body.get("id"))).orElse(null);
        if (row == null) {
            for (StaffShiftOverride existing : shiftOverrideRepo
                    .findByTenantIdAndShiftDateOrderByResourceIdAsc(tenant.getId(), date)) {
                if (resourceId.equals(existing.getResourceId())) row = existing;
            }
        }
        if (row == null) row = new StaffShiftOverride();
        if (row.getTenantId() != null && !row.getTenantId().equals(tenant.getId())) {
            throw new IllegalArgumentException("Shift not found.");
        }
        row.setTenantId(tenant.getId());
        row.setResourceId(resourceId);
        row.setShiftDate(date);
        row.setBranchId(body.get("branchId") == null ? resource.getBranchId() : longVal(body.get("branchId")));
        row.setClosed(bool(body.get("closed")) || bool(body.get("leave")));
        row.setOpenTime(text(body.get("openTime"), "10:00"));
        row.setCloseTime(text(body.get("closeTime"), "18:00"));
        String bs = text(body.get("breakStartTime"), "");
        String be = text(body.get("breakEndTime"), "");
        row.setBreakStartTime(bs.isEmpty() ? null : bs);
        row.setBreakEndTime(be.isEmpty() ? null : be);
        row.setNote(text(body.get("note"), ""));
        if (!row.isClosed()) {
            validateHoursRow(shiftAsHoursRow(row));
        }
        return shiftView(shiftOverrideRepo.save(row));
    }

    @DeleteMapping("/{tenantCode}/roster/shifts/{id}")
    public Map<String, Object> deleteShift(@RequestHeader(value = "Authorization", required = false) String auth,
                                           @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        if (shiftOverrideRepo != null) {
            StaffShiftOverride row = shiftOverrideRepo.findById(id).orElse(null);
            if (row != null && tenant.getId().equals(row.getTenantId())) shiftOverrideRepo.delete(row);
        }
        return ok();
    }

    /** Copy one week's date shifts to another week; materialises weekly roster if needed. */
    @PostMapping("/{tenantCode}/roster/copy-week")
    public Map<String, Object> copyWeek(@RequestHeader(value = "Authorization", required = false) String auth,
                                        @PathVariable String tenantCode,
                                        @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        if (shiftOverrideRepo == null) throw new IllegalStateException("Roster unavailable.");
        LocalDate from = LocalDate.parse(text(body.get("fromWeekStart"), ""));
        from = from.minusDays(from.getDayOfWeek().getValue() - 1L);
        LocalDate to = LocalDate.parse(text(body.get("toWeekStart"), ""));
        to = to.minusDays(to.getDayOfWeek().getValue() - 1L);
        List<StaffShiftOverride> source = shiftOverrideRepo
                .findByTenantIdAndShiftDateBetweenOrderByShiftDateAscResourceIdAsc(
                        tenant.getId(), from, from.plusDays(6));
        // Replace target-week overrides for copied staff so copy is predictable.
        java.util.Set<Long> copiedResources = new java.util.HashSet<Long>();
        if (!source.isEmpty()) {
            for (StaffShiftOverride row : source) copiedResources.add(row.getResourceId());
        } else {
            for (BookingResource r : resourceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
                if (r.isActive()) copiedResources.add(r.getId());
            }
        }
        for (StaffShiftOverride row : shiftOverrideRepo
                .findByTenantIdAndShiftDateBetweenOrderByShiftDateAscResourceIdAsc(
                        tenant.getId(), to, to.plusDays(6))) {
            if (copiedResources.contains(row.getResourceId())) shiftOverrideRepo.delete(row);
        }
        int copied = 0;
        if (!source.isEmpty()) {
            for (StaffShiftOverride row : source) {
                StaffShiftOverride next = new StaffShiftOverride();
                next.setTenantId(tenant.getId());
                next.setResourceId(row.getResourceId());
                next.setBranchId(row.getBranchId());
                next.setShiftDate(to.plusDays(row.getShiftDate().toEpochDay() - from.toEpochDay()));
                next.setOpenTime(row.getOpenTime());
                next.setCloseTime(row.getCloseTime());
                next.setBreakStartTime(row.getBreakStartTime());
                next.setBreakEndTime(row.getBreakEndTime());
                next.setClosed(row.isClosed());
                next.setNote(row.getNote());
                shiftOverrideRepo.save(next);
                copied++;
            }
        } else {
            for (BookingResource resource : resourceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
                if (!resource.isActive()) continue;
                for (int i = 0; i < 7; i++) {
                    WorkingHours hours = null;
                    WorkingHours business = null;
                    for (WorkingHours h : hoursRepo.findByTenantIdOrderByDayOfWeekAsc(tenant.getId())) {
                        if (h.getDayOfWeek() != i + 1) continue;
                        if (resource.getId().equals(h.getResourceId())) hours = h;
                        if (h.getResourceId() == null && h.getBranchId() == null) business = h;
                    }
                    WorkingHours use = hours != null ? hours : business;
                    if (use == null) continue;
                    StaffShiftOverride next = new StaffShiftOverride();
                    next.setTenantId(tenant.getId());
                    next.setResourceId(resource.getId());
                    next.setBranchId(resource.getBranchId());
                    next.setShiftDate(to.plusDays(i));
                    next.setOpenTime(use.getOpenTime());
                    next.setCloseTime(use.getCloseTime());
                    next.setBreakStartTime(use.getBreakStartTime());
                    next.setBreakEndTime(use.getBreakEndTime());
                    next.setClosed(use.isClosed());
                    shiftOverrideRepo.save(next);
                    copied++;
                }
            }
        }
        Map<String, Object> out = ok();
        out.put("copied", copied);
        out.put("toWeekStart", to.toString());
        return out;
    }

    private Map<String, Object> shiftAsHoursRow(StaffShiftOverride row) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("dayOfWeek", row.getShiftDate().getDayOfWeek().getValue());
        map.put("openTime", row.getOpenTime());
        map.put("closeTime", row.getCloseTime());
        map.put("breakStartTime", row.getBreakStartTime() == null ? "" : row.getBreakStartTime());
        map.put("breakEndTime", row.getBreakEndTime() == null ? "" : row.getBreakEndTime());
        map.put("closed", row.isClosed());
        return map;
    }

    private List<String> rosterWarnings(Tenant tenant, LocalDate monday, Long branchId) {
        List<String> warnings = new ArrayList<String>();
        List<BookingResource> resources = calendar.activeResources(tenant, branchId);
        java.util.Map<Long, String> resourceNames = new LinkedHashMap<Long, String>();
        for (BookingResource r : resources) resourceNames.put(r.getId(), r.getName());
        if (shiftOverrideRepo != null) {
            java.util.Set<String> seen = new java.util.HashSet<String>();
            for (StaffShiftOverride row : shiftOverrideRepo
                    .findByTenantIdAndShiftDateBetweenOrderByShiftDateAscResourceIdAsc(
                            tenant.getId(), monday, monday.plusDays(6))) {
                String key = row.getResourceId() + ":" + row.getShiftDate();
                if (!seen.add(key)) {
                    warnings.add("Duplicate shift for " + resourceNames.get(row.getResourceId())
                            + " on " + row.getShiftDate() + ".");
                }
                if (!row.isClosed() && row.getBreakStartTime() != null && row.getBreakEndTime() == null) {
                    warnings.add("Break end missing for " + resourceNames.get(row.getResourceId())
                            + " on " + row.getShiftDate() + ".");
                }
            }
        }
        for (BookingServiceItem service : serviceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (!service.isActive()) continue;
            boolean skilled = false;
            for (BookingResource r : resources) {
                if (r.getServiceIds() == null || r.getServiceIds().trim().isEmpty()
                        || ("," + r.getServiceIds() + ",").contains("," + service.getId() + ",")) {
                    skilled = true;
                    break;
                }
            }
            if (!skilled) warnings.add("No staff/room has the skill for " + service.getName() + ".");
        }
        for (int i = 0; i < 7; i++) {
            LocalDate date = monday.plusDays(i);
            Instant noon = date.atTime(12, 0).atZone(BookingCalendarService.ZONE).toInstant();
            int capacity = calendar.capacityAt(tenant, date, noon, noon.plusSeconds(1800), null, null, branchId);
            if (!resources.isEmpty() && capacity == 0) {
                warnings.add("No roster capacity at noon on " + date + " (leave/off, break, skills or capacity 0).");
            }
        }
        return warnings;
    }

    private Map<String, Object> capacityOverrideView(CalendarCapacityOverride row) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", row.getId());
        m.put("date", row.getOverrideDate().toString());
        m.put("capacity", row.getCapacity());
        m.put("branchId", row.getBranchId());
        m.put("serviceId", row.getServiceId());
        m.put("note", row.getNote());
        return m;
    }

    private Map<String, Object> shiftView(StaffShiftOverride row) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", row.getId());
        m.put("resourceId", row.getResourceId());
        m.put("branchId", row.getBranchId());
        m.put("date", row.getShiftDate().toString());
        m.put("openTime", row.getOpenTime());
        m.put("closeTime", row.getCloseTime());
        m.put("breakStartTime", row.getBreakStartTime());
        m.put("breakEndTime", row.getBreakEndTime());
        m.put("closed", row.isClosed());
        m.put("leave", row.isClosed());
        m.put("note", row.getNote());
        return m;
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
        m.put("capacityPerSlot", s.getCapacityPerSlot());
        m.put("branchId", s.getBranchId());
        return m;
    }

    private Map<String, Object> resourceView(BookingResource r) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", r.getId()); m.put("name", r.getName()); m.put("kind", r.getKind()); m.put("active", r.isActive());
        m.put("branchId", r.getBranchId());
        List<Long> skills = new ArrayList<Long>();
        if (r.getServiceIds() != null) {
            for (String part : r.getServiceIds().split(",")) {
                Long id = longVal(part.trim());
                if (id != null) skills.add(id);
            }
        }
        m.put("serviceIds", skills);
        return m;
    }

    private Map<String, Object> hoursView(WorkingHours h) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", h.getId()); m.put("resourceId", h.getResourceId()); m.put("dayOfWeek", h.getDayOfWeek());
        m.put("openTime", h.getOpenTime()); m.put("closeTime", h.getCloseTime()); m.put("closed", h.isClosed());
        m.put("breakStartTime", h.getBreakStartTime()); m.put("breakEndTime", h.getBreakEndTime());
        m.put("branchId", h.getBranchId());
        m.put("capacityPerSlot", h.getCapacityPerSlot());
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
        m.put("branchId", b.getBranchId());
        m.put("durationMinutes", b.getDurationMinutes());
        m.put("serviceIds", b.getServiceIds());
        m.put("teamOverride", Boolean.TRUE.equals(b.getTeamOverride()));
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

    private static Integer nullableCapacity(Object v) {
        if (v == null || String.valueOf(v).trim().isEmpty()) return null;
        return Integer.valueOf(clamp(intVal(v, 1), 0, 100));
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
