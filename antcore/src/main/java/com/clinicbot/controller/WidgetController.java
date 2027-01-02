package com.clinicbot.controller;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.BookingServiceItem;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.LeadType;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.BookingServiceItemRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.BookingAvailabilityService;
import com.clinicbot.service.BookingCalendarService;
import com.clinicbot.service.ConversationService;
import com.clinicbot.service.CustomerMessageService;
import com.clinicbot.service.LoyaltyService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.RagService;
import com.clinicbot.service.WalletPassService;
import com.clinicbot.service.WidgetService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Website widget + public booking page.
 * Portal: /api/widget/{tenantCode} settings, snippet, analytics.
 * Public: /api/public/widget/{key}/... guarded by domain allowlist, privacy
 * consent, honeypot + rate limits. Bookings are ALWAYS team-confirm requests
 * (SENT_TO_RECEPTIONIST) — the public page never promises a slot.
 */
@RestController
@RequestMapping("/api")
public class WidgetController {

    private static final Logger log = LoggerFactory.getLogger(WidgetController.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");

    private final PortalAuthService portalAuthService;
    private final WidgetService widget;
    private final TenantRepository tenantRepository;
    private final LeadRepository leadRepository;
    private final BookingRequestRepository bookingRepo;
    private final BookingServiceItemRepository serviceRepo;
    private final PromotionRepository promotionRepo;
    private final ChatLogRepository chatLogRepo;
    private final CustomerMessageService customerMessageService;
    private final ConversationService conversationService;
    private final BookingCalendarService calendar;
    private final LoyaltyService loyaltyService;
    private final AppProperties appProperties;
    private WalletPassService walletPassService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWalletPassService(WalletPassService walletPassService) {
        this.walletPassService = walletPassService;
    }

    private BookingAvailabilityService bookingAvailabilityService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBookingAvailabilityService(BookingAvailabilityService bookingAvailabilityService) {
        this.bookingAvailabilityService = bookingAvailabilityService;
    }

    public WidgetController(PortalAuthService portalAuthService, WidgetService widget,
                            TenantRepository tenantRepository, LeadRepository leadRepository,
                            BookingRequestRepository bookingRepo, BookingServiceItemRepository serviceRepo,
                            PromotionRepository promotionRepo, ChatLogRepository chatLogRepo,
                            CustomerMessageService customerMessageService,
                            ConversationService conversationService, BookingCalendarService calendar,
                            LoyaltyService loyaltyService, AppProperties appProperties) {
        this.portalAuthService = portalAuthService;
        this.widget = widget;
        this.tenantRepository = tenantRepository;
        this.leadRepository = leadRepository;
        this.bookingRepo = bookingRepo;
        this.serviceRepo = serviceRepo;
        this.promotionRepo = promotionRepo;
        this.chatLogRepo = chatLogRepo;
        this.customerMessageService = customerMessageService;
        this.conversationService = conversationService;
        this.calendar = calendar;
        this.loyaltyService = loyaltyService;
        this.appProperties = appProperties;
    }

    // ================= portal =================

    @GetMapping("/widget/{tenantCode}")
    public Map<String, Object> settings(@RequestHeader(value = "Authorization", required = false) String auth,
                                        @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        String key = widget.ensureKey(tenant, false);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("widgetEnabled", widget.widgetEnabled(tenant));
        out.put("bookingPageEnabled", widget.bookingEnabled(tenant));
        out.put("key", key);
        out.put("domains", tenant.getWidgetDomains());
        out.put("color", WidgetService.validColor(tenant.getWidgetColor(), WidgetService.DEFAULT_COLOR));
        out.put("accent", WidgetService.validColor(tenant.getWidgetAccent(), WidgetService.DEFAULT_ACCENT));
        out.put("logoUrl", tenant.getWidgetLogoUrl());
        out.put("greeting", tenant.getWidgetGreeting());
        out.put("consentText", tenant.getWidgetConsentText());
        out.put("snippet", WidgetService.snippet(appProperties.getPublicBaseUrl(), key));
        out.put("bookingUrl", WidgetService.bookingUrl(appProperties.getPublicBaseUrl(), key));
        out.put("calendarEnabled", calendar.enabled(tenant));
        out.put("analytics", analytics(tenant));
        return out;
    }

    @PutMapping("/widget/{tenantCode}")
    public Map<String, Object> save(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        if (body == null) body = new LinkedHashMap<String, Object>();
        if (body.containsKey("widgetEnabled")) tenant.setWidgetEnabled(Boolean.valueOf(bool(body.get("widgetEnabled"))));
        if (body.containsKey("bookingPageEnabled")) tenant.setBookingPageEnabled(Boolean.valueOf(bool(body.get("bookingPageEnabled"))));
        if (body.containsKey("domains")) tenant.setWidgetDomains(WidgetService.normalizeDomains(str(body.get("domains"))));
        if (body.containsKey("color")) tenant.setWidgetColor(WidgetService.validColor(str(body.get("color")), WidgetService.DEFAULT_COLOR));
        if (body.containsKey("accent")) tenant.setWidgetAccent(WidgetService.validColor(str(body.get("accent")), WidgetService.DEFAULT_ACCENT));
        if (body.containsKey("logoUrl")) tenant.setWidgetLogoUrl(WidgetService.validLogoUrl(str(body.get("logoUrl"))));
        if (body.containsKey("greeting")) tenant.setWidgetGreeting(clip(str(body.get("greeting")), 500));
        if (body.containsKey("consentText")) tenant.setWidgetConsentText(clip(str(body.get("consentText")), 1000));
        tenantRepository.save(tenant);
        return settings(auth, tenantCode);
    }

    @PostMapping("/widget/{tenantCode}/rotate-key")
    public Map<String, Object> rotate(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        widget.ensureKey(tenant, true);
        return settings(auth, tenantCode);
    }

    private Map<String, Object> analytics(Tenant tenant) {
        Instant now = Instant.now();
        Instant d7 = now.minusSeconds(7L * 86400L);
        Instant d30 = now.minusSeconds(30L * 86400L);
        int leads = 0, leads7 = 0, leads30 = 0, handovers = 0, consented = 0;
        List<Map<String, Object>> recent = new ArrayList<Map<String, Object>>();
        for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (!isWebLead(lead)) continue;
            leads++;
            Instant created = lead.getCreatedAt();
            if (created != null && created.isAfter(d7)) leads7++;
            if (created != null && created.isAfter(d30)) leads30++;
            if (lead.isHandover()) handovers++;
            if (lead.getWebConsentAt() != null) consented++;
            if (recent.size() < 10) {
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("name", lead.getName());
                row.put("phone", lead.getPhone());
                row.put("status", lead.getStatus() == null ? null : lead.getStatus().name());
                row.put("source", lead.getReferralSource());
                row.put("handover", lead.isHandover());
                row.put("createdAt", lead.getCreatedAt());
                row.put("lastMessageAt", lead.getLastMessageAt());
                recent.add(row);
            }
        }
        int bookings = 0, bookings30 = 0, pending = 0;
        for (BookingRequest b : bookingRepo.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (b.getWaUser() == null || !b.getWaUser().startsWith("web:")) continue;
            bookings++;
            if (b.getCreatedAt() != null && b.getCreatedAt().isAfter(d30)) bookings30++;
            if (BookingRequest.SENT_TO_RECEPTIONIST.equals(b.getStatus())) pending++;
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("leads", leads);
        out.put("leads7d", leads7);
        out.put("leads30d", leads30);
        out.put("bookings", bookings);
        out.put("bookings30d", bookings30);
        out.put("pendingBookings", pending);
        out.put("handovers", handovers);
        out.put("consented", consented);
        out.put("conversionPct", leads == 0 ? 0 : Math.round(1000.0 * bookings / leads) / 10.0);
        out.put("recentLeads", recent);
        return out;
    }

    static boolean isWebLead(Lead lead) {
        return lead != null && ((lead.getWaUser() != null && lead.getWaUser().startsWith("web:"))
                || "website".equalsIgnoreCase(lead.getChannel() == null ? "" : lead.getChannel()));
    }

    // ================= public =================

    @RequestMapping(value = "/public/widget/{key}/**", method = RequestMethod.OPTIONS)
    public ResponseEntity<Void> preflight(@PathVariable String key,
                                          @RequestHeader(value = "Origin", required = false) String origin,
                                          HttpServletRequest request) {
        Tenant tenant = widget.byKey(key);
        HttpHeaders headers = corsHeaders(tenant, origin, request);
        return new ResponseEntity<Void>(headers, headers.isEmpty() ? HttpStatus.FORBIDDEN : HttpStatus.OK);
    }

    @GetMapping("/public/widget/{key}/config")
    public ResponseEntity<Map<String, Object>> config(@PathVariable String key,
            @RequestHeader(value = "Origin", required = false) String origin, HttpServletRequest request) {
        Tenant tenant = widget.byKey(key);
        ResponseEntity<Map<String, Object>> denied = guard(tenant, origin, request, "config", 120, 60000L);
        if (denied != null) return denied;
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("businessName", tenant.getName());
        out.put("widgetEnabled", widget.widgetEnabled(tenant));
        out.put("bookingPageEnabled", widget.bookingEnabled(tenant));
        out.put("color", WidgetService.validColor(tenant.getWidgetColor(), WidgetService.DEFAULT_COLOR));
        out.put("accent", WidgetService.validColor(tenant.getWidgetAccent(), WidgetService.DEFAULT_ACCENT));
        out.put("logoUrl", tenant.getWidgetLogoUrl());
        out.put("greeting", tenant.getWidgetGreeting());
        out.put("consentText", tenant.getWidgetConsentText());
        out.put("locale", tenant.getLocale());
        out.put("bookingUrl", WidgetService.bookingUrl(appProperties.getPublicBaseUrl(), key));
        out.put("promotions", promotions(tenant));
        out.put("stampPrograms", stampPrograms(tenant));
        return ok(tenant, origin, request, out);
    }

    /** Lead capture (name/phone/email + consent) without starting a chat. */
    @PostMapping("/public/widget/{key}/lead")
    public ResponseEntity<Map<String, Object>> lead(@PathVariable String key,
            @RequestHeader(value = "Origin", required = false) String origin,
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        Tenant tenant = widget.byKey(key);
        ResponseEntity<Map<String, Object>> denied = guard(tenant, origin, request, "lead", 10, 600000L);
        if (denied != null) return denied;
        if (!widget.widgetEnabled(tenant) && !widget.bookingEnabled(tenant)) return error(tenant, origin, request, HttpStatus.FORBIDDEN, "Widget is off.");
        if (body == null || !bool(body.get("consent"))) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "Consent is required.");
        if (WidgetService.looksSpam(str(body.get("message")), str(body.get("hp")))) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "Rejected.");
        String webUser = WidgetService.webUser(str(body.get("sessionId")));
        if (webUser == null) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "sessionId is required.");
        Lead lead = upsertLead(tenant, webUser, body, "Website widget");
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("status", "ok");
        out.put("leadId", lead.getId());
        return ok(tenant, origin, request, out);
    }

    /** Website chat: same bot, lead, handover and inbox as WhatsApp/Messenger. */
    @PostMapping("/public/widget/{key}/chat")
    public ResponseEntity<Map<String, Object>> chat(@PathVariable String key,
            @RequestHeader(value = "Origin", required = false) String origin,
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        Tenant tenant = widget.byKey(key);
        ResponseEntity<Map<String, Object>> denied = guard(tenant, origin, request, "chat", 30, 60000L);
        if (denied != null) return denied;
        if (!widget.widgetEnabled(tenant)) return error(tenant, origin, request, HttpStatus.FORBIDDEN, "Widget is off.");
        if (body == null || !bool(body.get("consent"))) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "Consent is required.");
        String text = clip(str(body.get("message")), 1000);
        if (text == null || text.trim().isEmpty()) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "Message is required.");
        if (WidgetService.looksSpam(text, str(body.get("hp")))) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "Rejected.");
        String webUser = WidgetService.webUser(str(body.get("sessionId")));
        if (webUser == null) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "sessionId is required.");
        upsertLead(tenant, webUser, body, "Website widget");
        final List<String> sent = new ArrayList<String>();
        RagService.AskResult result;
        try {
            result = customerMessageService.handle(tenant, webUser, text.trim(),
                    new CustomerMessageService.ReplySender() {
                        public String send(String message) { sent.add(message); return "web"; }
                    }, "website", str(body.get("name")));
        } catch (IllegalStateException e) {
            return error(tenant, origin, request, HttpStatus.SERVICE_UNAVAILABLE, "Chat is unavailable right now.");
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        String reply = result == null ? "" : result.getAnswer();
        if ((reply == null || reply.trim().isEmpty()) && !sent.isEmpty()) reply = sent.get(sent.size() - 1);
        out.put("reply", reply == null ? "" : reply);
        out.put("handover", result != null && (result.isHandover() || result.isBotPaused()));
        out.put("botPaused", result != null && result.isBotPaused());
        return ok(tenant, origin, request, out);
    }

    /** Poll staff/bot lines for this visitor session (human handover replies). */
    @GetMapping("/public/widget/{key}/messages")
    public ResponseEntity<Map<String, Object>> messages(@PathVariable String key,
            @RequestHeader(value = "Origin", required = false) String origin,
            @RequestParam String sessionId,
            @RequestParam(required = false) Long afterId, HttpServletRequest request) {
        Tenant tenant = widget.byKey(key);
        ResponseEntity<Map<String, Object>> denied = guard(tenant, origin, request, "poll", 120, 60000L);
        if (denied != null) return denied;
        String webUser = WidgetService.webUser(sessionId);
        if (webUser == null) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "sessionId is required.");
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        long lastId = afterId == null ? 0L : afterId.longValue();
        for (ChatLog row : chatLogRepo.findByTenantIdAndWaUserOrderByCreatedAtAsc(tenant.getId(), webUser)) {
            if (row.getId() == null || row.getId().longValue() <= (afterId == null ? 0L : afterId.longValue())) continue;
            lastId = Math.max(lastId, row.getId().longValue());
            String answer = row.getAnswer() == null ? "" : row.getAnswer().trim();
            boolean staff = answer.startsWith("[staff]");
            if (staff) answer = answer.substring("[staff]".length()).trim();
            if (answer.isEmpty() || CustomerMessageService.HELD_ANSWER.equals(answer)) continue;
            // The visitor already saw bot replies inline from /chat; polling is for staff lines.
            if (!staff && afterId != null) continue;
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("id", row.getId());
            item.put("from", staff ? "staff" : "bot");
            item.put("text", answer);
            item.put("at", row.getCreatedAt());
            rows.add(item);
        }
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), webUser).orElse(null);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("messages", rows);
        out.put("lastId", lastId);
        out.put("handover", lead != null && lead.isHandover());
        return ok(tenant, origin, request, out);
    }

    @PostMapping("/public/widget/{key}/handover")
    public ResponseEntity<Map<String, Object>> handover(@PathVariable String key,
            @RequestHeader(value = "Origin", required = false) String origin,
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        Tenant tenant = widget.byKey(key);
        ResponseEntity<Map<String, Object>> denied = guard(tenant, origin, request, "handover", 10, 600000L);
        if (denied != null) return denied;
        if (body == null || !bool(body.get("consent"))) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "Consent is required.");
        String webUser = WidgetService.webUser(str(body.get("sessionId")));
        if (webUser == null) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "sessionId is required.");
        Lead lead = upsertLead(tenant, webUser, body, "Website widget");
        conversationService.markHandover(tenant, lead, "website_handover");
        conversationService.notifyStaff(tenant, "Website visitor asked for a human: "
                + (lead.getName() == null ? webUser : lead.getName())
                + (lead.getPhone() == null ? "" : " " + lead.getPhone()));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("status", "handover");
        out.put("handover", true);
        return ok(tenant, origin, request, out);
    }

    @GetMapping("/public/widget/{key}/booking")
    public ResponseEntity<Map<String, Object>> bookingInfo(@PathVariable String key,
            @RequestHeader(value = "Origin", required = false) String origin, HttpServletRequest request) {
        Tenant tenant = widget.byKey(key);
        ResponseEntity<Map<String, Object>> denied = guard(tenant, origin, request, "booking-info", 120, 60000L);
        if (denied != null) return denied;
        if (!widget.bookingEnabled(tenant)) return error(tenant, origin, request, HttpStatus.FORBIDDEN, "Booking page is off.");
        List<Map<String, Object>> services = new ArrayList<Map<String, Object>>();
        for (BookingServiceItem s : serviceRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (!s.isActive()) continue;
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", s.getId());
            row.put("name", s.getName());
            row.put("durationMinutes", s.getDurationMinutes());
            services.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("businessName", tenant.getName());
        out.put("color", WidgetService.validColor(tenant.getWidgetColor(), WidgetService.DEFAULT_COLOR));
        out.put("accent", WidgetService.validColor(tenant.getWidgetAccent(), WidgetService.DEFAULT_ACCENT));
        out.put("logoUrl", tenant.getWidgetLogoUrl());
        out.put("consentText", tenant.getWidgetConsentText());
        out.put("locale", tenant.getLocale());
        out.put("calendarEnabled", calendar.enabled(tenant));
        out.put("services", services);
        out.put("promotions", promotions(tenant));
        out.put("stampPrograms", stampPrograms(tenant));
        return ok(tenant, origin, request, out);
    }

    @GetMapping("/public/widget/{key}/slots")
    public ResponseEntity<Map<String, Object>> slots(@PathVariable String key,
            @RequestHeader(value = "Origin", required = false) String origin,
            @RequestParam String date, @RequestParam(required = false) Long serviceId,
            HttpServletRequest request) {
        Tenant tenant = widget.byKey(key);
        ResponseEntity<Map<String, Object>> denied = guard(tenant, origin, request, "slots", 120, 60000L);
        if (denied != null) return denied;
        if (!widget.bookingEnabled(tenant)) return error(tenant, origin, request, HttpStatus.FORBIDDEN, "Booking page is off.");
        LocalDate day;
        try {
            day = LocalDate.parse(date);
        } catch (Exception e) {
            return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "date must be yyyy-MM-dd.");
        }
        if (day.isBefore(LocalDate.now(ZONE)) || day.isAfter(LocalDate.now(ZONE).plusDays(90))) {
            return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "Pick a date within the next 90 days.");
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
        for (Instant slot : calendar.availableSlots(tenant, day, serviceId, null)) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("start", slot.toString());
            row.put("label", fmt.format(slot.atZone(ZONE)));
            rows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("date", day.toString());
        out.put("calendarEnabled", calendar.enabled(tenant));
        out.put("slots", rows);
        return ok(tenant, origin, request, out);
    }

    /** Public booking request — always pending team confirm, never auto-confirmed here. */
    @PostMapping("/public/widget/{key}/booking")
    public ResponseEntity<Map<String, Object>> book(@PathVariable String key,
            @RequestHeader(value = "Origin", required = false) String origin,
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        Tenant tenant = widget.byKey(key);
        ResponseEntity<Map<String, Object>> denied = guard(tenant, origin, request, "book", 10, 600000L);
        if (denied != null) return denied;
        if (!widget.bookingEnabled(tenant)) return error(tenant, origin, request, HttpStatus.FORBIDDEN, "Booking page is off.");
        if (body == null || !bool(body.get("consent"))) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "Consent is required.");
        if (WidgetService.looksSpam(str(body.get("note")), str(body.get("hp")))) return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "Rejected.");
        String name = clip(str(body.get("name")), 128);
        String phone = clip(str(body.get("phone")), 64);
        if (name == null || name.trim().isEmpty() || phone == null || phone.trim().length() < 7) {
            return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "Name and phone are required.");
        }
        String webUser = WidgetService.webUser(str(body.get("sessionId")));
        if (webUser == null) webUser = "web:booking-" + Math.abs((tenant.getId() + phone).hashCode());
        Lead lead = upsertLead(tenant, webUser, body, "Website booking page");

        Long serviceId = longVal(body.get("serviceId"));
        BookingServiceItem service = null;
        if (serviceId != null) {
            service = serviceRepo.findById(serviceId).orElse(null);
            if (service != null && !tenant.getId().equals(service.getTenantId())) service = null;
        }
        Instant slotStart = parseInstant(str(body.get("slotStart")));
        String preferredDate = clip(str(body.get("preferredDate")), 64);
        String preferredTime = clip(str(body.get("preferredTime")), 64);
        if (calendar.enabled(tenant) && slotStart != null) {
            LocalDate day = slotStart.atZone(ZONE).toLocalDate();
            if (!calendar.availableSlots(tenant, day, serviceId, null).contains(slotStart)) {
                return error(tenant, origin, request, HttpStatus.CONFLICT, "That time was just taken. Pick another slot.");
            }
            preferredDate = day.toString();
            preferredTime = DateTimeFormatter.ofPattern("HH:mm").format(slotStart.atZone(ZONE));
        }
        if (preferredDate == null || preferredDate.trim().isEmpty()) {
            return error(tenant, origin, request, HttpStatus.BAD_REQUEST, "Pick a date.");
        }
        // Customers cannot book within 2 hours from now — offer later slots.
        if (bookingAvailabilityService != null
                && (bookingAvailabilityService.isTooSoon(slotStart, Instant.now())
                        || bookingAvailabilityService.preferenceTooSoon(
                                preferredDate, preferredTime, Instant.now()))) {
            return error(tenant, origin, request, HttpStatus.BAD_REQUEST,
                    "Bookings must be made at least 2 hours ahead. Please pick a later time.");
        }
        BookingRequest booking = new BookingRequest();
        booking.setTenantId(tenant.getId());
        booking.setWaUser(webUser);
        booking.setLeadId(lead.getId());
        booking.setBranchId(lead.getBranchId());
        booking.setName(name.trim());
        booking.setPhone(phone.trim());
        booking.setTreatment(service != null ? service.getName() : clip(str(body.get("serviceName")), 255));
        booking.setServiceId(service == null ? null : service.getId());
        booking.setPreferredDate(preferredDate.trim());
        booking.setPreferredTime(preferredTime == null ? null : preferredTime.trim());
        if (slotStart != null && calendar.enabled(tenant)) {
            BookingCalendarService.DurationPlan plan = service != null
                    ? calendar.durationPlanForService(tenant, service.getId())
                    : calendar.durationPlan(tenant, booking.getTreatment());
            if (!plan.known || !calendar.holdSlot(tenant, booking, slotStart,
                    service == null ? null : service.getId(), null, booking.getBranchId(), plan, false)) {
                return error(tenant, origin, request, HttpStatus.CONFLICT,
                        "That time was just taken or duration needs team check. Pick another slot or contact the team.");
            }
        } else if (slotStart != null) {
            booking.setSlotStart(slotStart);
            booking.setSlotEnd(slotStart.plusSeconds(60L * calendar.durationFor(tenant, service)));
            booking.setDurationMinutes(Integer.valueOf(calendar.durationFor(tenant, service)));
            booking.setHoldExpiresAt(Instant.now().plusSeconds(3600L * calendar.holdHours(tenant)));
        }
        booking.setAnswers("[{\"field\":\"source\",\"question\":\"Source\",\"answer\":\"Website booking page\"}"
                + (str(body.get("note")) == null ? "" : ",{\"field\":\"note\",\"question\":\"Note\",\"answer\":\""
                + jsonEscape(clip(str(body.get("note")), 500)) + "\"}") + "]");
        booking.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
        booking.setSentAt(Instant.now());
        booking.setNotifiedVia("dashboard");
        booking = bookingRepo.save(booking);
        conversationService.notifyStaff(tenant, "New website booking request (team to confirm): "
                + name.trim() + " " + phone.trim() + " — "
                + (booking.getTreatment() == null ? "service" : booking.getTreatment())
                + " on " + preferredDate + (preferredTime == null ? "" : " " + preferredTime));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("status", "pending_team_confirm");
        out.put("bookingId", booking.getId());
        out.put("message", "Request received. Our team will confirm your appointment shortly — this is not confirmed yet.");
        return ok(tenant, origin, request, out);
    }

    /** Stamp balance lookup by exact phone (rate-limited; returns stamps only, no profile). */
    @GetMapping("/public/widget/{key}/stamp")
    public ResponseEntity<Map<String, Object>> stamp(@PathVariable String key,
            @RequestHeader(value = "Origin", required = false) String origin,
            @RequestParam String phone, HttpServletRequest request) {
        Tenant tenant = widget.byKey(key);
        ResponseEntity<Map<String, Object>> denied = guard(tenant, origin, request, "stamp", 20, 600000L);
        if (denied != null) return denied;
        String digits = phone == null ? "" : phone.replaceAll("[^0-9]", "");
        Lead match = null;
        if (digits.length() >= 7) {
            for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
                String candidate = lead.getPhone() == null ? "" : lead.getPhone().replaceAll("[^0-9]", "");
                String wa = lead.getWaUser() == null ? "" : lead.getWaUser().replaceAll("[^0-9]", "");
                if (digits.equals(candidate) || digits.equals(wa)
                        || (digits.length() >= 9 && (candidate.endsWith(digits.substring(digits.length() - 9))
                        || wa.endsWith(digits.substring(digits.length() - 9))))) {
                    match = lead;
                    break;
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("found", match != null);
        java.util.List<Map<String, Object>> cards = match == null
                ? new ArrayList<Map<String, Object>>() : loyaltyService.cards(tenant, match);
        boolean walletReady = walletPassService != null
                && Boolean.TRUE.equals(walletPassService.status().get("anyConfigured"));
        if (walletReady && match != null) {
            for (Map<String, Object> card : cards) {
                if ("active".equals(String.valueOf(card.get("status")))) {
                    try {
                        card.put("walletUrl", walletPassService.landingUrl(tenant, match,
                                String.valueOf(card.get("id")),
                                card.get("cardId") instanceof Number
                                        ? Long.valueOf(((Number) card.get("cardId")).longValue()) : null));
                    } catch (RuntimeException ignored) {
                        // No wallet link rather than a broken stamp lookup.
                    }
                }
            }
        }
        out.put("cards", cards);
        out.put("walletConfigured", Boolean.valueOf(walletReady));
        out.put("stampPrograms", stampPrograms(tenant));
        return ok(tenant, origin, request, out);
    }

    // ================= helpers =================

    private Lead upsertLead(Tenant tenant, String webUser, Map<String, Object> body, String source) {
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), webUser).orElse(null);
        if (lead == null) {
            lead = new Lead();
            lead.setTenantId(tenant.getId());
            lead.setWaUser(webUser);
            lead.setStatus(LeadStatus.NEW);
            lead.setLeadType(LeadType.WARM);
        }
        lead.setChannel("website");
        if (lead.getReferralSource() == null || lead.getReferralSource().trim().isEmpty()) {
            lead.setReferralSource(source);
        }
        String name = clip(str(body.get("name")), 128);
        if (name != null && !name.trim().isEmpty()) lead.setName(name.trim());
        String phone = clip(str(body.get("phone")), 64);
        if (phone != null && phone.trim().length() >= 7) lead.setPhone(phone.trim());
        String email = clip(str(body.get("email")), 128);
        if (email != null && email.contains("@")) {
            lead.setCustomAnswers("{\"email\":\"" + jsonEscape(email.trim()) + "\"}");
        }
        if (bool(body.get("consent"))) {
            lead.setWebConsentAt(Instant.now());
            lead.setWebConsentSource(source);
        }
        lead.setLastMessageAt(Instant.now());
        return leadRepository.save(lead);
    }

    private List<Map<String, Object>> promotions(Tenant tenant) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        LocalDate today = LocalDate.now(ZONE);
        for (Promotion p : promotionRepo.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (!p.runsOn(today)) continue;
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", p.getId());
            row.put("title", p.getTitle());
            row.put("details", p.getDetails());
            row.put("category", p.getCategory());
            row.put("endsOn", p.getEndsOn() == null ? null : p.getEndsOn().toString());
            row.put("stampGoal", p.getStampGoal());
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> stampPrograms(Tenant tenant) {
        try {
            return loyaltyService.events(tenant);
        } catch (RuntimeException e) {
            log.warn("Stamp programs unavailable for {}: {}", tenant.getCode(), e.getMessage());
            return new ArrayList<Map<String, Object>>();
        }
    }

    /** Null = allowed. Checks key, domain allowlist and rate limit. */
    private ResponseEntity<Map<String, Object>> guard(Tenant tenant, String origin,
            HttpServletRequest request, String bucket, int max, long windowMs) {
        if (tenant == null) {
            return new ResponseEntity<Map<String, Object>>(msg("Unknown widget key."), HttpStatus.NOT_FOUND);
        }
        String ownHost = null;
        try {
            ownHost = new java.net.URI(appProperties.getPublicBaseUrl()).getHost();
        } catch (Exception ignored) { }
        if (origin != null && !WidgetService.domainAllowed(tenant.getWidgetDomains(), origin, ownHost)) {
            return new ResponseEntity<Map<String, Object>>(msg("Domain not allowed."), HttpStatus.FORBIDDEN);
        }
        if (origin == null && request != null && "POST".equalsIgnoreCase(request.getMethod())
                && WidgetService.normalizeDomains(tenant.getWidgetDomains()) != null) {
            return new ResponseEntity<Map<String, Object>>(msg("Domain not allowed."), HttpStatus.FORBIDDEN);
        }
        String ip = clientIp(request);
        if (!widget.allow(bucket + ":" + tenant.getId() + ":" + ip, max, windowMs)) {
            return new ResponseEntity<Map<String, Object>>(msg("Too many requests. Please wait a moment."), corsHeaders(tenant, origin, request), HttpStatus.TOO_MANY_REQUESTS);
        }
        return null;
    }

    private HttpHeaders corsHeaders(Tenant tenant, String origin, HttpServletRequest request) {
        HttpHeaders headers = new HttpHeaders();
        if (tenant == null || origin == null) return headers;
        String ownHost = null;
        try {
            ownHost = new java.net.URI(appProperties.getPublicBaseUrl()).getHost();
        } catch (Exception ignored) { }
        if (!WidgetService.domainAllowed(tenant.getWidgetDomains(), origin, ownHost)) return headers;
        headers.set("Access-Control-Allow-Origin", origin);
        headers.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        headers.set("Access-Control-Allow-Headers", "Content-Type");
        headers.set("Access-Control-Max-Age", "86400");
        headers.set("Vary", "Origin");
        return headers;
    }

    private ResponseEntity<Map<String, Object>> ok(Tenant tenant, String origin,
            HttpServletRequest request, Map<String, Object> body) {
        return new ResponseEntity<Map<String, Object>>(body, corsHeaders(tenant, origin, request), HttpStatus.OK);
    }

    private ResponseEntity<Map<String, Object>> error(Tenant tenant, String origin,
            HttpServletRequest request, HttpStatus status, String message) {
        return new ResponseEntity<Map<String, Object>>(msg(message), corsHeaders(tenant, origin, request), status);
    }

    private Map<String, Object> msg(String message) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("message", message);
        return out;
    }

    private String clientIp(HttpServletRequest request) {
        if (request == null) return "unknown";
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.trim().isEmpty()) return forwarded.split(",")[0].trim();
        return request.getRemoteAddr() == null ? "unknown" : request.getRemoteAddr();
    }

    private Instant parseInstant(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        try {
            return Instant.parse(value.trim());
        } catch (Exception e) {
            return null;
        }
    }

    static boolean bool(Object value) {
        if (value instanceof Boolean) return ((Boolean) value).booleanValue();
        return value != null && "true".equalsIgnoreCase(String.valueOf(value).trim());
    }

    static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    static String clip(String value, int max) {
        if (value == null) return null;
        String v = value.trim();
        return v.length() > max ? v.substring(0, max) : v;
    }

    static Long longVal(Object value) {
        if (value == null) return null;
        try {
            return Long.valueOf(String.valueOf(value).trim());
        } catch (Exception e) {
            return null;
        }
    }

    static String jsonEscape(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }
}
