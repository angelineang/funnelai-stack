package com.clinicbot.controller;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.KnowledgeDocument;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.PromotionCategory;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.KnowledgeDocumentRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.QaCacheEntryRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.service.BookingReminderService;
import com.clinicbot.service.ConversationService;
import com.clinicbot.service.CustomerMessageService;
import com.clinicbot.service.FacebookMessengerService;
import com.clinicbot.service.KnowledgeFileStore;
import com.clinicbot.domain.KnowledgeTombstone;
import com.clinicbot.repository.KnowledgeTombstoneRepository;
import com.clinicbot.service.KnowledgeConflictDetector;
import com.clinicbot.service.KnowledgeQuota;
import com.clinicbot.service.KnowledgeTombstones;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.SubscriptionBillingService;
import com.clinicbot.service.TelemetryService;
import com.clinicbot.domain.PortalUser;
import com.clinicbot.service.WhatsAppInboundService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api")
public class ConversationController {

    private static final Logger log = LoggerFactory.getLogger(ConversationController.class);

    private final ConversationService conversationService;
    private final LeadRepository leadRepository;
    private final BookingRequestRepository bookingRequestRepository;
    private final PromotionRepository promotionRepository;
    private final KnowledgeChunkRepository knowledgeChunkRepository;
    private final KnowledgeDocumentRepository knowledgeDocumentRepository;
    private final QaCacheEntryRepository qaCacheEntryRepository;
    private final SubscriptionBillingService subscriptionBillingService;
    private final PortalAuthService portalAuthService;
    private final WhatsAppInboundService whatsAppInboundService;
    private final KnowledgeFileStore knowledgeFileStore;
    private final TelemetryService telemetryService;
    private final FacebookMessengerService facebookMessengerService;
    private BookingReminderService bookingReminderService;
    private com.clinicbot.service.CustomerPaymentService customerPayments;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCustomerPayments(com.clinicbot.service.CustomerPaymentService customerPayments) {
        this.customerPayments = customerPayments;
    }
    private ChatLogRepository chatLogRepository;
    private KnowledgeTombstoneRepository knowledgeTombstoneRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setKnowledgeTombstoneRepository(KnowledgeTombstoneRepository repository) {
        this.knowledgeTombstoneRepository = repository;
    }
    private com.clinicbot.service.LoyaltyService loyaltyService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setLoyaltyService(com.clinicbot.service.LoyaltyService loyaltyService) {
        this.loyaltyService = loyaltyService;
    }
    private com.clinicbot.service.VoiceNoteService voiceNoteService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setVoiceNoteService(com.clinicbot.service.VoiceNoteService voiceNoteService) {
        this.voiceNoteService = voiceNoteService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBookingReminderService(BookingReminderService bookingReminderService) {
        this.bookingReminderService = bookingReminderService;
    }

    private com.clinicbot.service.TeamInboxService teamInboxService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTeamInboxService(com.clinicbot.service.TeamInboxService teamInboxService) {
        this.teamInboxService = teamInboxService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setChatLogRepository(ChatLogRepository chatLogRepository) {
        this.chatLogRepository = chatLogRepository;
    }

    public ConversationController(ConversationService conversationService,
                                  LeadRepository leadRepository,
                                  BookingRequestRepository bookingRequestRepository,
                                  PromotionRepository promotionRepository,
                                  KnowledgeChunkRepository knowledgeChunkRepository,
                                  KnowledgeDocumentRepository knowledgeDocumentRepository,
                                  QaCacheEntryRepository qaCacheEntryRepository,
                                  SubscriptionBillingService subscriptionBillingService,
                                  PortalAuthService portalAuthService,
                                  WhatsAppInboundService whatsAppInboundService,
                                  KnowledgeFileStore knowledgeFileStore,
                                  TelemetryService telemetryService,
                                  FacebookMessengerService facebookMessengerService) {
        this.conversationService = conversationService;
        this.leadRepository = leadRepository;
        this.bookingRequestRepository = bookingRequestRepository;
        this.promotionRepository = promotionRepository;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.knowledgeDocumentRepository = knowledgeDocumentRepository;
        this.qaCacheEntryRepository = qaCacheEntryRepository;
        this.subscriptionBillingService = subscriptionBillingService;
        this.portalAuthService = portalAuthService;
        this.whatsAppInboundService = whatsAppInboundService;
        this.knowledgeFileStore = knowledgeFileStore;
        this.telemetryService = telemetryService;
        this.facebookMessengerService = facebookMessengerService;
    }

    /** Body {"active": false} hands the chat back to the bot; true pauses the bot for that customer. */
    @PostMapping("/leads/{tenantCode}/{waUser}/handover")
    public Map<String, Object> handover(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode, @PathVariable String waUser,
                                        @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        boolean active = Boolean.parseBoolean(String.valueOf(body.get("active")));
        Lead lead = conversationService.setHandover(tenant, waUser, active);
        if (!active) {
            answerHeldAfterHandback(tenant, waUser);
        }
        return LeadViews.lead(lead);
    }


    /**
     * Reveal one customer's full IC on explicit staff click. Portal-authenticated,
     * tenant-scoped (another company's customer is not found), audit-logged
     * (actor, tenant, customer, time — never the IC value). List/detail APIs
     * return the IC masked; this is the only endpoint that returns it in full.
     */
    @PostMapping("/leads/{tenantCode}/{waUser}/ic/reveal")
    public Map<String, Object> revealIc(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode, @PathVariable String waUser) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        String ic = lead == null ? null : lead.getIc();
        if (ic == null || ic.trim().isEmpty()) {
            BookingRequest booking = conversationService.latestBooking(tenant, waUser);
            ic = booking == null ? null : booking.getIc();
        }
        PortalUser actor = portalAuthService.findSessionUser(authorization);
        String actorLabel = actor == null ? "unknown"
                : (actor.getEmail() != null && !actor.getEmail().trim().isEmpty()
                        ? actor.getEmail().trim()
                        : (actor.getUsername() != null && !actor.getUsername().trim().isEmpty()
                                ? actor.getUsername().trim() : "user#" + actor.getId()));
        boolean found = ic != null && !ic.trim().isEmpty();
        log.info("IC reveal tenant={} customer={} actor={} found={}",
                tenant.getCode(), waUser, actorLabel, Boolean.valueOf(found));
        if (telemetryService != null) {
            telemetryService.recordEvent("privacy", "ic.reveal", waUser,
                    "actor=" + actorLabel + " found=" + found,
                    tenant.getId(), tenant.getCode(), found ? 200 : 404);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ic", found ? ic.trim() : null);
        return out;
    }

    /**
     * Customer profile pop-out data. A Messenger PSID / Instagram IGSID is
     * Page-scoped: Meta exposes no public profile link for it, so this returns
     * name/avatar (Graph profile_pic when Meta allows), masked channel ID,
     * real contact only, and the Business Suite inbox link for the Page.
     * The full channel ID is never in this payload.
     */
    @GetMapping("/leads/{tenantCode}/{waUser}/profile")
    public Map<String, Object> customerProfile(@RequestHeader(value = "Authorization", required = false) String authorization,
                                               @PathVariable String tenantCode, @PathVariable String waUser) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        String channel = LeadViews.channelOf(lead);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("name", LeadViews.displayName(lead));
        out.put("leadId", lead == null ? null : lead.getId());
        out.put("username", lead == null ? null : lead.getWaUsername());
        out.put("channel", channel);
        out.put("contact", LeadViews.displayContact(lead, waUser));
        out.put("channelIdMasked", LeadViews.channelIdMasked(lead, waUser));
        out.put("channelIdLabel", LeadViews.channelIdLabel(lead));
        out.put("avatarUrl", "facebook".equals(channel) && facebookMessengerService != null
                ? facebookMessengerService.profilePicUrl(tenant, waUser) : null);
        out.put("businessSuiteUrl", "facebook".equals(channel) && facebookMessengerService != null
                ? facebookMessengerService.businessSuiteInboxUrl(tenant) : null);
        out.put("canCopyChannelId", Boolean.valueOf(portalAuthService.canEditModelKeys(authorization)));
        return out;
    }

    /**
     * Reveal/copy the full channel ID (PSID/IGSID). Owner/admin of this tenant
     * only, audit-logged (actor, tenant, time — never the ID value in telemetry).
     */
    @PostMapping("/leads/{tenantCode}/{waUser}/channel-id/reveal")
    public Map<String, Object> revealChannelId(@RequestHeader(value = "Authorization", required = false) String authorization,
                                               @PathVariable String tenantCode, @PathVariable String waUser) {
        Tenant tenant = portalAuthService.requireChannelEditor(authorization, tenantCode);
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        String actorLabel = portalAuthService.actorLabel(authorization);
        boolean found = lead != null;
        log.info("Channel ID reveal tenant={} actor={} found={}", tenant.getCode(), actorLabel, Boolean.valueOf(found));
        if (telemetryService != null) {
            telemetryService.recordEvent("privacy", "channel_id.reveal", LeadViews.channelIdMasked(lead, waUser),
                    "actor=" + actorLabel + " found=" + found,
                    tenant.getId(), tenant.getCode(), found ? 200 : 404);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("channelId", found ? waUser : null);
        out.put("channelIdLabel", LeadViews.channelIdLabel(lead));
        return out;
    }

    @GetMapping("/inbox/{tenantCode}")
    public Map<String, Object> inbox(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode,
                                     @RequestParam String waUser,
                                     @RequestParam(value = "beforeId", required = false) Long beforeId,
                                     @RequestParam(value = "limit", required = false) Integer limit) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (beforeId != null) {
            ConversationService.OlderInbox page = conversationService.olderInbox(
                    tenant, waUser, beforeId.longValue(), limit == null ? 30 : limit.intValue());
            List<Map<String, Object>> messages = new ArrayList<Map<String, Object>>();
            for (ChatLog log : page.getMessages()) {
                messages.add(inboxRow(log));
            }
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("waUser", waUser);
            out.put("messages", messages);
            out.put("hasMore", Boolean.valueOf(page.isHasMore()));
            return out;
        }
        int pageSize = limit == null ? ConversationService.INBOX_PAGE : limit.intValue();
        ConversationService.OlderInbox page = conversationService.recentInbox(tenant, waUser, pageSize);
        List<Map<String, Object>> messages = new ArrayList<Map<String, Object>>();
        for (ChatLog log : page.getMessages()) {
            messages.add(inboxRow(log));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("waUser", waUser);
        out.put("messages", messages);
        out.put("hasMore", Boolean.valueOf(page.isHasMore()));
        BookingRequest booking = conversationService.latestBooking(tenant, waUser);
        if (booking != null) {
            out.put("booking", LeadViews.booking(booking));
        }
        return out;
    }

    /** Remembers which of this company's chatbot agents answers the conversation. Body: waUser, agentId. */
    @PostMapping("/inbox/{tenantCode}/agent")
    public Map<String, Object> assignAgent(@RequestHeader(value = "Authorization", required = false) String authorization,
                                           @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String waUser = text(body, "waUser");
        if (waUser.isEmpty()) {
            throw new IllegalArgumentException("waUser is required");
        }
        return LeadViews.lead(conversationService.assignAgent(tenant, waUser, longValue(body.get("agentId"))));
    }

    /**
     * Writes a suggested reply from the company persona into the staff box.
     * Does not send it. Body: waUser.
     */
    @PostMapping("/inbox/{tenantCode}/suggest")
    public Map<String, Object> suggestReply(@RequestHeader(value = "Authorization", required = false) String authorization,
                                            @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String waUser = text(body, "waUser");
        if (waUser.isEmpty()) {
            throw new IllegalArgumentException("waUser is required");
        }
        return conversationService.suggestReply(tenant, waUser, longValue(body.get("agentId")));
    }

    /** Staff reply on the same clinic Meta WhatsApp number (coexistence). Body: waUser, text. */
    @PostMapping("/inbox/{tenantCode}/reply")
    public Map<String, Object> staffReply(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String waUser = body.get("waUser");
        String text = body.get("text");
        if (waUser == null || waUser.trim().isEmpty()) {
            throw new IllegalArgumentException("waUser is required");
        }
        Instant waitingSince = teamInboxService == null ? null
                : teamInboxService.waitingSinceFor(tenant, waUser.trim());
        Lead lead = conversationService.staffReply(tenant, waUser.trim(), text);
        recordFirstResponse(tenant, waUser.trim(), authorization, waitingSince);
        Map<String, Object> out = new LinkedHashMap<String, Object>(LeadViews.lead(lead));
        out.put("status", "sent");
        return out;
    }

    @GetMapping("/voice-notes/{tenantCode}")
    public Map<String, Object> voiceSettings(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return voiceNoteService.settings(tenant);
    }

    @PostMapping("/voice-notes/{tenantCode}")
    public Map<String, Object> saveVoiceSettings(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                 @PathVariable String tenantCode,
                                                 @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return voiceNoteService.saveSettings(tenant, body == null ? new HashMap<String, Object>() : body);
    }

    /** Staff voice reply (multipart: waUser, file). Transcript stored for search/learning. */
    @PostMapping(value = "/inbox/{tenantCode}/reply-voice", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> staffVoiceReply(@RequestHeader(value = "Authorization", required = false) String authorization,
                                               @PathVariable String tenantCode,
                                               @RequestParam("waUser") String waUser,
                                               @RequestParam("file") org.springframework.web.multipart.MultipartFile file) throws Exception {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Instant waitingSince = teamInboxService == null ? null
                : teamInboxService.waitingSinceFor(tenant, waUser.trim());
        ChatLog row = voiceNoteService.staffVoiceReply(tenant, waUser.trim(), file.getBytes(),
                file.getContentType() == null ? "audio/webm" : file.getContentType());
        recordFirstResponse(tenant, waUser.trim(), authorization, waitingSince);
        return inboxRow(row);
    }

    /** Voice playback, tenant-scoped. side=question|answer. */
    @GetMapping("/inbox/{tenantCode}/media/{chatLogId}")
    public ResponseEntity<byte[]> voiceMedia(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @PathVariable String tenantCode, @PathVariable Long chatLogId,
                                             @RequestParam(required = false, defaultValue = "question") String side) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        ChatLog row = chatLogRepository == null ? null : chatLogRepository.findById(chatLogId).orElse(null);
        if (row == null || !tenant.getId().equals(row.getTenantId())) {
            return ResponseEntity.notFound().build();
        }
        boolean answer = "answer".equals(side);
        String b64 = answer ? row.getAnswerAudioBase64() : row.getQuestionAudioBase64();
        String mime = answer ? row.getAnswerAudioMime() : row.getQuestionAudioMime();
        if (b64 == null || b64.isEmpty()) return ResponseEntity.notFound().build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, mime == null ? "audio/ogg" : mime)
                .body(java.util.Base64.getDecoder().decode(b64));
    }

    /** Resume the bot for this customer on the same clinic number. Body: waUser. */
    /** Re-send a reply Meta rejected (deliveryStatus=failed/mock). Body: chatLogId. */
    @PostMapping("/inbox/{tenantCode}/retry-delivery")
    public Map<String, Object> retryDelivery(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Long chatLogId = longValue(body == null ? null : body.get("chatLogId"));
        if (chatLogId == null) {
            throw new IllegalArgumentException("chatLogId is required");
        }
        // Reminder bubbles retry through the reminder logic (24h window ->
        // approved template), not a free-form resend Meta would reject again.
        if (bookingReminderService != null && chatLogRepository != null) {
            ChatLog existing = chatLogRepository.findById(chatLogId).orElse(null);
            if (existing != null && tenant.getId().equals(existing.getTenantId())
                    && "[reminder]".equals(existing.getQuestion())) {
                return inboxRow(bookingReminderService.retryReminder(tenant, existing));
            }
        }
        ChatLog row = conversationService.retryDelivery(tenant, chatLogId);
        return inboxRow(row);
    }

    @PostMapping("/inbox/{tenantCode}/handover/clear")
    public Map<String, Object> clearHandover(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String waUser = body.get("waUser");
        if (waUser == null || waUser.trim().isEmpty()) {
            throw new IllegalArgumentException("waUser is required");
        }
        Lead lead = conversationService.clearHandover(tenant, waUser.trim());
        answerHeldAfterHandback(tenant, waUser.trim());
        return LeadViews.lead(lead);
    }

    private void recordFirstResponse(Tenant tenant, String waUser, String authorization,
                                     Instant waitingSince) {
        if (teamInboxService == null) return;
        try {
            teamInboxService.recordFirstResponse(tenant, waUser,
                    portalAuthService.findSessionUser(authorization), waitingSince, Instant.now());
        } catch (RuntimeException ex) {
            log.warn("Team inbox first-response record failed for {}: {}", waUser, ex.getMessage());
        }
    }

    private void answerHeldAfterHandback(Tenant tenant, String waUser) {
        try {
            whatsAppInboundService.answerHeldAfterHandback(tenant, waUser);
        } catch (RuntimeException ex) {
            log.warn("Handback bot reply failed for {}: {}", waUser, ex.getMessage());
        }
    }

    @GetMapping("/bookings/{tenantCode}")
    public Map<String, Object> bookings(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        conversationService.ensureListedBookings(tenant);
        Map<String, Lead> leadsByWa = new HashMap<String, Lead>();
        for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (lead.getWaUser() != null && !leadsByWa.containsKey(lead.getWaUser())) {
                leadsByWa.put(lead.getWaUser(), lead);
            }
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (BookingRequest b : bookingRequestRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            rows.add(LeadViews.bookingDetail(b, leadsByWa.get(b.getWaUser())));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("bookings", bookingRequestsForCrm(rows));
        return out;
    }

    /**
     * CRM Booking requests: only real requests with a preferred date,
     * newest preferred date first. Backfilled/expired leads with no date
     * are not booking requests and must not bury dated rows. A confirmed
     * slot supplies the date when the captured preferred date is blank.
     */
    static List<Map<String, Object>> bookingRequestsForCrm(List<Map<String, Object>> rows) {
        List<Map<String, Object>> dated = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            if (row == null) continue;
            Object preferred = row.get("preferredDate");
            if ((preferred == null || preferred.toString().trim().isEmpty())
                    && row.get("slotStart") instanceof Instant) {
                java.time.ZonedDateTime slot = ((Instant) row.get("slotStart"))
                        .atZone(ZoneId.of("Asia/Kuala_Lumpur"));
                row.put("preferredDate", slot.toLocalDate().toString());
                Object time = row.get("preferredTime");
                if (time == null || time.toString().trim().isEmpty()) {
                    row.put("preferredTime", slot.toLocalTime().toString());
                }
                preferred = row.get("preferredDate");
            }
            if (preferred != null && !preferred.toString().trim().isEmpty()) {
                dated.add(row);
            }
        }
        Collections.sort(dated, new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                LocalDate da = preferredLocalDate(a.get("preferredDate"));
                LocalDate db = preferredLocalDate(b.get("preferredDate"));
                if (da != null && db != null) {
                    int byDate = db.compareTo(da);
                    if (byDate != 0) return byDate;
                } else if (da != null) {
                    return -1;
                } else if (db != null) {
                    return 1;
                }
                Instant ca = a.get("createdAt") instanceof Instant ? (Instant) a.get("createdAt") : null;
                Instant cb = b.get("createdAt") instanceof Instant ? (Instant) b.get("createdAt") : null;
                if (ca != null && cb != null) {
                    int byCreated = cb.compareTo(ca);
                    if (byCreated != 0) return byCreated;
                } else if (ca != null) {
                    return -1;
                } else if (cb != null) {
                    return 1;
                }
                long ia = a.get("id") instanceof Number ? ((Number) a.get("id")).longValue() : 0L;
                long ib = b.get("id") instanceof Number ? ((Number) b.get("id")).longValue() : 0L;
                return Long.compare(ib, ia);
            }
        });
        return dated;
    }

    private static LocalDate preferredLocalDate(Object value) {
        if (value == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d{4}-\\d{2}-\\d{2})").matcher(value.toString());
        if (!m.find()) return null;
        try {
            return LocalDate.parse(m.group(1));
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    /** The team checked a request that arrived in the customer's own message and confirms it. */
    @PostMapping("/bookings/{tenantCode}/{bookingId}/confirm")
    public Map<String, Object> confirmBooking(@RequestHeader(value = "Authorization", required = false) String authorization,
                                              @PathVariable String tenantCode,
                                              @PathVariable Long bookingId) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        BookingRequest booking = conversationService.confirmByTeam(tenant, bookingId);
        String text = conversationService.bookingTeamConfirmedMessage(tenant, tenant.getLocale(), booking);
        // Deposit rule: link goes out only now, after team confirm (mock flow).
        if (customerPayments != null) {
            try {
                String depositText = customerPayments.onBookingConfirmed(tenant, booking);
                if (depositText != null && !depositText.trim().isEmpty()) {
                    text = text + "\n\n" + depositText;
                }
            } catch (RuntimeException ex) {
                log.warn("Deposit on confirm failed for booking {}: {}", bookingId, ex.getMessage());
            }
        }
        try {
            conversationService.staffReply(tenant, booking.getWaUser(), text, false);
        } catch (RuntimeException ex) {
            log.warn("Booking confirm message failed for {}: {}", booking.getWaUser(), ex.getMessage());
        }
        return LeadViews.booking(booking);
    }

    /** The team declines a waiting request and tells the customer in the same chat. */
    @PostMapping("/bookings/{tenantCode}/{bookingId}/reject")
    public Map<String, Object> rejectBooking(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @PathVariable String tenantCode,
                                             @PathVariable Long bookingId) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        BookingRequest booking = conversationService.rejectByTeam(tenant, bookingId);
        String text = conversationService.bookingTeamRejectedMessage(tenant, tenant.getLocale(), booking);
        try {
            conversationService.staffReply(tenant, booking.getWaUser(), text, false);
        } catch (RuntimeException ex) {
            log.warn("Booking reject message failed for {}: {}", booking.getWaUser(), ex.getMessage());
        }
        return LeadViews.booking(booking);
    }

    @GetMapping("/promotions/{tenantCode}")
    public Map<String, Object> promotions(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (Promotion p : promotionRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            Map<String, Object> row = LeadViews.promotion(p);
            row.put("runningToday", p.runsOn(today));
            boolean expired = p.getEndsOn() != null && p.getEndsOn().isBefore(today);
            row.put("expired", Boolean.valueOf(expired));
            rows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("today", today);
        out.put("promotions", rows);
        return out;
    }

    /** Body: title, details, startsOn (yyyy-mm-dd, required), endsOn (yyyy-mm-dd, optional). */
    @PostMapping("/promotions/{tenantCode}")
    public Map<String, Object> addPromotion(@RequestHeader(value = "Authorization", required = false) String authorization,
                                            @PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String title = body.get("title");
        if (title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("Promotion title is required");
        }
        Promotion p = new Promotion();
        p.setTenantId(tenant.getId());
        p.setTitle(title.trim());
        p.setDetails(body.get("details"));
        p.setRemarks(body.get("remarks"));
        p.setCategory(body.get("category"));
        p.setStampGoal(PromotionCategory.stampGoal(p.getCategory(), body.get("stampGoal")));
        p.setStampReward("stamp".equals(p.getCategory()) ? clip(body.get("stampReward"), 160) : null);
        p.setStartsOn(date(body.get("startsOn")));
        p.setEndsOn(date(body.get("endsOn")));
        requireFutureWindow(p.getStartsOn(), p.getEndsOn(), LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur")));
        Promotion saved = promotionRepository.save(p);
        if (loyaltyService != null) {
            loyaltyService.syncPromotionProgram(tenant, saved);
        }
        return LeadViews.promotion(saved);
    }

    /** Body: {"active": false} deactivates a verified promo. */
    @PatchMapping("/promotions/{tenantCode}/{id}")
    public Map<String, Object> patchPromotion(@RequestHeader(value = "Authorization", required = false) String authorization,
                                              @PathVariable String tenantCode, @PathVariable Long id,
                                              @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Promotion p = promotionRepository.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Promotion not found"));
        if (body.containsKey("active")) {
            p.setActive(Boolean.parseBoolean(String.valueOf(body.get("active"))));
        }
        if (body.containsKey("title") && body.get("title") != null) {
            String title = String.valueOf(body.get("title")).trim();
            if (!title.isEmpty()) {
                p.setTitle(title);
            }
        }
        if (body.containsKey("details")) {
            p.setDetails(body.get("details") == null ? null : String.valueOf(body.get("details")));
        }
        if (body.containsKey("remarks")) {
            p.setRemarks(body.get("remarks") == null ? null : String.valueOf(body.get("remarks")));
        }
        if (body.containsKey("category")) {
            p.setCategory(body.get("category") == null ? "" : String.valueOf(body.get("category")));
        }
        if (body.containsKey("category") || body.containsKey("stampGoal")) {
            Object rawGoal = body.get("stampGoal");
            p.setStampGoal(PromotionCategory.stampGoal(p.getCategory(), rawGoal == null ? "" : String.valueOf(rawGoal)));
        }
        if (body.containsKey("stampReward") || body.containsKey("category")) {
            Object rawReward = body.get("stampReward");
            p.setStampReward("stamp".equals(p.getCategory())
                    ? clip(rawReward == null ? p.getStampReward() : String.valueOf(rawReward), 160) : null);
        }
        if (body.containsKey("startsOn")) {
            p.setStartsOn(date(body.get("startsOn") == null ? "" : String.valueOf(body.get("startsOn"))));
        }
        if (body.containsKey("endsOn")) {
            p.setEndsOn(date(body.get("endsOn") == null ? "" : String.valueOf(body.get("endsOn"))));
        }
        if (body.containsKey("startsOn") || body.containsKey("endsOn") || body.containsKey("title")) {
            if (p.getStartsOn() == null) {
                throw new IllegalArgumentException("Start date is required.");
            }
            if (p.getEndsOn() != null && !p.getEndsOn().isAfter(p.getStartsOn())) {
                throw new IllegalArgumentException("End date must be after the start date.");
            }
        }
        Promotion saved = promotionRepository.save(p);
        if (loyaltyService != null) {
            loyaltyService.syncPromotionProgram(tenant, saved);
            loyaltyService.syncPromotionCards(tenant, saved);
        }
        return LeadViews.promotion(saved);
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    @DeleteMapping("/promotions/{tenantCode}/{id}")
    public Map<String, Object> deletePromotion(@RequestHeader(value = "Authorization", required = false) String authorization,
                                               @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Promotion p = promotionRepository.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Promotion not found"));
        promotionRepository.delete(p);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("status", "deleted");
        return out;
    }

    @GetMapping("/knowledge/{tenantCode}/file/{documentKey}")
    public ResponseEntity<byte[]> knowledgeFile(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                @PathVariable String tenantCode,
                                                @PathVariable String documentKey) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        List<KnowledgeDocument> docs = knowledgeDocumentRepository.findByTenantIdAndDocumentKey(tenant.getId(), documentKey);
        if (docs.isEmpty() || docs.get(0).getStorageKey() == null || docs.get(0).getStorageKey().trim().isEmpty()) {
            throw new IllegalArgumentException("That uploaded file is no longer stored.");
        }
        KnowledgeDocument doc = docs.get(0);
        byte[] bytes = knowledgeFileStore.read(doc.getStorageKey());
        String name = doc.getFileName() == null || doc.getFileName().trim().isEmpty() ? "upload.bin" : doc.getFileName().trim();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition(name))
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(bytes);
    }

    @GetMapping("/knowledge/{tenantCode}")
    public Map<String, Object> knowledge(@RequestHeader(value = "Authorization", required = false) String authorization,
                                         @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        List<KnowledgeDocument> documents = knowledgeDocumentRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        Map<String, KnowledgeDocument> byKey = new HashMap<String, KnowledgeDocument>();
        for (int i = 0; i < documents.size(); i++) {
            KnowledgeDocument doc = documents.get(i);
            String key = doc.getDocumentKey() == null ? "" : doc.getDocumentKey().trim();
            if (!key.isEmpty()) {
                byKey.put(key, doc);
            }
        }
        Set<String> seen = new HashSet<String>();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        List<KnowledgeChunk> allChunks =
                knowledgeChunkRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        for (KnowledgeChunk c : allChunks) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", c.getId());
            row.put("title", c.getTitle());
            row.put("documentKey", c.getDocumentKey());
            row.put("documentTitle", c.getDocumentTitle());
            row.put("source", c.getSource());
            String text = c.getContent() == null ? "" : c.getContent().trim();
            row.put("content", text);
            row.put("snippet", text.length() > 180 ? text.substring(0, 180) : text);
            row.put("createdAt", c.getCreatedAt() == null ? null : c.getCreatedAt().toString());
            // Stage A governance metadata; null on chunks stored before it.
            row.put("contentHash", c.getContentHash());
            row.put("documentHash", c.getDocumentHash());
            row.put("version", c.getVersion());
            row.put("effectiveAt", c.getEffectiveAt() == null ? null : c.getEffectiveAt().toString());
            row.put("sectionPath", c.getSectionPath());
            row.put("chunkIndex", c.getChunkIndex());
            row.put("pipelineVersion", c.getPipelineVersion());
            row.put("uploadedBy", c.getUploadedBy());
            row.put("branchId", c.getBranchId());
            // Stage B: superseded chunks stay visible to staff, hidden from the bot.
            row.put("supersededAt", c.getSupersededAt() == null ? null : c.getSupersededAt().toString());
            row.put("supersededBy", c.getSupersededBy());
            String key = c.getDocumentKey() == null ? "" : c.getDocumentKey().trim();
            if (!key.isEmpty()) {
                seen.add(key);
                addDocumentFields(row, byKey.get(key));
            }
            rows.add(row);
        }
        for (int i = 0; i < documents.size(); i++) {
            KnowledgeDocument doc = documents.get(i);
            String key = doc.getDocumentKey() == null ? "" : doc.getDocumentKey().trim();
            if (key.isEmpty() || seen.contains(key) || !openStatus(doc.getStatus())) {
                continue;
            }
            rows.add(pendingRow(doc));
        }
        sortKnowledgeNewestFirst(rows);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("chunks", rows);
        long used = knowledgeChunkRepository.countByTenantId(tenant.getId());
        int limit = KnowledgeQuota.limit(tenant.getKnowledgePlan());
        out.put("used", Long.valueOf(used));
        out.put("plan", tenant.getKnowledgePlan());
        out.put("included", limit < 0 ? null : Integer.valueOf(limit));
        out.put("unlimited", Boolean.valueOf(limit < 0));
        out.put("paid", Boolean.valueOf(!"REGULAR".equals(tenant.getKnowledgePlan())));
        // Stage B staff warnings: same-topic conflicts (old vs new values,
        // newest wins) and the tombstone audit of deleted/replaced documents.
        List<KnowledgeConflictDetector.View> views = new ArrayList<KnowledgeConflictDetector.View>();
        for (int i = 0; i < allChunks.size() && i < 3000; i++) {
            views.add(KnowledgeConflictDetector.ofChunk(allChunks.get(i)));
        }
        List<Map<String, Object>> conflicts = new ArrayList<Map<String, Object>>();
        for (KnowledgeConflictDetector.Conflict conflict
                : KnowledgeConflictDetector.detect(views, 20)) {
            conflicts.add(conflict.toMap());
        }
        out.put("conflicts", conflicts);
        List<Map<String, Object>> tombstones = new ArrayList<Map<String, Object>>();
        if (knowledgeTombstoneRepository != null) {
            List<KnowledgeTombstone> stones =
                    knowledgeTombstoneRepository.findByTenantIdOrderByDeletedAtDesc(tenant.getId());
            for (int i = 0; i < stones.size() && i < 20; i++) {
                tombstones.add(KnowledgeTombstones.view(stones.get(i)));
            }
        }
        out.put("tombstones", tombstones);
        return out;
    }

    @PostMapping("/knowledge/{tenantCode}/subscribe")
    public Map<String, Object> subscribeKnowledge(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                  @PathVariable String tenantCode,
                                                  @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return subscriptionBillingService.subscribeKnowledge(tenant, body.get("plan"));
    }

    /** Removing knowledge also clears cached answers, which may quote it. */
    @Transactional
    @DeleteMapping("/knowledge/{tenantCode}/{id}")
    public Map<String, Object> deleteKnowledge(@RequestHeader(value = "Authorization", required = false) String authorization,
                                               @PathVariable String tenantCode,
                                               @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        knowledgeChunkRepository.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Knowledge chunk not found"));
        List<Object> ids = new ArrayList<Object>();
        ids.add(id);
        return finishKnowledgeDelete(tenant, ids);
    }

    /** Deletes every chunk of each selected document, not only the first part. */
    @Transactional
    @PostMapping("/knowledge/{tenantCode}/delete")
    public Map<String, Object> deleteKnowledgeSelection(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                        @PathVariable String tenantCode,
                                                        @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Object raw = body == null ? null : body.get("ids");
        if (!(raw instanceof List)) {
            throw new IllegalArgumentException("Choose knowledge to delete.");
        }
        return finishKnowledgeDelete(tenant, (List<?>) raw);
    }

    @Transactional
    @DeleteMapping("/knowledge/{tenantCode}/cache")
    public Map<String, Object> clearCache(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("cacheCleared", qaCacheEntryRepository.deleteByTenant(tenant.getId()));
        return out;
    }

    /**
     * Stage B delete: tombstone first, chunks/documents/files removed, QA
     * cache cleared, then verified — a retrieval query for each deleted
     * document key must return 0 rows before success is reported.
     */
    private Map<String, Object> finishKnowledgeDelete(Tenant tenant, List<?> ids) {
        DeleteOutcome outcome = deleteKnowledgeIds(tenant, ids);
        if (outcome.removed == 0) {
            throw new IllegalArgumentException("Knowledge chunk not found");
        }
        int cleared = qaCacheEntryRepository.deleteByTenant(tenant.getId());
        knowledgeChunkRepository.flush();
        long remaining = 0L;
        for (String key : outcome.documentKeys) {
            remaining += knowledgeChunkRepository.countByTenantIdAndDocumentKey(tenant.getId(), key);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("status", "deleted");
        out.put("removed", Integer.valueOf(outcome.removed));
        out.put("cacheCleared", cleared);
        out.put("verifiedRemoved", Boolean.valueOf(remaining == 0L));
        out.put("remainingChunks", Long.valueOf(remaining));
        List<Map<String, Object>> stones = new ArrayList<Map<String, Object>>();
        for (KnowledgeTombstone stone : outcome.tombstones) {
            stones.add(KnowledgeTombstones.view(stone));
        }
        out.put("tombstones", stones);
        return out;
    }

    private static final class DeleteOutcome {
        private int removed;
        private final Set<String> documentKeys = new HashSet<String>();
        private final List<KnowledgeTombstone> tombstones = new ArrayList<KnowledgeTombstone>();
    }

    private DeleteOutcome deleteKnowledgeIds(Tenant tenant, List<?> ids) {
        DeleteOutcome outcome = new DeleteOutcome();
        Set<String> seenKeys = new HashSet<String>();
        Set<Long> seenChunks = new HashSet<Long>();
        if (ids == null) {
            return outcome;
        }
        for (int i = 0; i < ids.size(); i++) {
            String token = knowledgeToken(ids.get(i));
            if (token.isEmpty()) {
                continue;
            }
            if (token.matches("[0-9]+")) {
                Long chunkId = Long.valueOf(token);
                if (!seenChunks.add(chunkId)) {
                    continue;
                }
                KnowledgeChunk chunk = knowledgeChunkRepository
                        .findByIdAndTenantId(chunkId, tenant.getId()).orElse(null);
                if (chunk == null) {
                    continue;
                }
                String key = chunk.getDocumentKey() == null ? "" : chunk.getDocumentKey().trim();
                if (!key.isEmpty()) {
                    if (!seenKeys.add(key)) {
                        continue;
                    }
                    outcome.removed += deleteDocument(tenant, key, outcome);
                } else {
                    List<KnowledgeChunk> one = new ArrayList<KnowledgeChunk>();
                    one.add(chunk);
                    outcome.tombstones.addAll(KnowledgeTombstones.record(
                            knowledgeTombstoneRepository, tenant.getId(), one,
                            KnowledgeTombstone.DELETED, tenant.getCode(), null, null));
                    knowledgeChunkRepository.delete(chunk);
                    outcome.removed++;
                }
            } else if (seenKeys.add(token)) {
                outcome.removed += deleteDocument(tenant, token, outcome);
            }
        }
        return outcome;
    }

    private int deleteDocument(Tenant tenant, String documentKey, DeleteOutcome outcome) {
        List<KnowledgeChunk> all =
                knowledgeChunkRepository.findByTenantIdAndDocumentKey(tenant.getId(), documentKey);
        int removed = 0;
        if (!all.isEmpty()) {
            outcome.tombstones.addAll(KnowledgeTombstones.record(
                    knowledgeTombstoneRepository, tenant.getId(), all,
                    KnowledgeTombstone.DELETED, tenant.getCode(), null, null));
            knowledgeChunkRepository.deleteAll(all);
            removed = all.size();
            outcome.documentKeys.add(documentKey);
        }
        List<KnowledgeDocument> docs =
                knowledgeDocumentRepository.findByTenantIdAndDocumentKey(tenant.getId(), documentKey);
        if (!docs.isEmpty()) {
            for (int i = 0; i < docs.size(); i++) {
                knowledgeFileStore.delete(docs.get(i).getStorageKey());
            }
            knowledgeDocumentRepository.deleteAll(docs);
            if (removed == 0) {
                removed = docs.size();
                outcome.documentKeys.add(documentKey);
            }
        }
        return removed;
    }

    /** Newest upload first. Missing timestamps stay at the bottom. */
    private static void sortKnowledgeNewestFirst(List<Map<String, Object>> rows) {
        Collections.sort(rows, new Comparator<Map<String, Object>>() {
            @Override
            public int compare(Map<String, Object> left, Map<String, Object> right) {
                Instant leftAt = createdInstant(left.get("createdAt"));
                Instant rightAt = createdInstant(right.get("createdAt"));
                if (leftAt == null && rightAt == null) {
                    return 0;
                }
                if (leftAt == null) {
                    return 1;
                }
                if (rightAt == null) {
                    return -1;
                }
                return rightAt.compareTo(leftAt);
            }
        });
    }

    private static Instant createdInstant(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    static String contentDisposition(String filename) {
        String name = filename == null ? "" : filename.trim().replace("\"", "").replace("\r", "").replace("\n", "");
        if (name.isEmpty()) {
            name = "upload.bin";
        }
        String encoded;
        try {
            encoded = java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException ex) {
            encoded = "upload.bin";
        }
        return "attachment; filename=\"" + name.replaceAll("[^\\x20-\\x7E]", "_") + "\"; filename*=UTF-8''" + encoded;
    }

    private static boolean openStatus(String status) {
        return KnowledgeDocument.EXTRACTING.equals(status) || KnowledgeDocument.FAILED.equals(status);
    }

    private static void addDocumentFields(Map<String, Object> row, KnowledgeDocument doc) {
        if (doc == null) {
            return;
        }
        if (doc.getFileName() != null && !doc.getFileName().trim().isEmpty()) {
            row.put("fileName", doc.getFileName());
        }
        if (doc.getFileSize() != null) {
            row.put("fileSize", doc.getFileSize());
        }
        if (doc.getStorageKey() != null && !doc.getStorageKey().trim().isEmpty()) {
            row.put("storedFile", Boolean.TRUE);
        }
        if (!openStatus(doc.getStatus())) {
            return;
        }
        row.put("status", doc.getStatus());
        if (doc.getError() != null && !doc.getError().trim().isEmpty()) {
            row.put("error", doc.getError());
        }
    }

    private static Map<String, Object> pendingRow(KnowledgeDocument doc) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", doc.getDocumentKey());
        row.put("title", doc.getTitle());
        row.put("documentKey", doc.getDocumentKey());
        row.put("documentTitle", doc.getTitle());
        row.put("source", doc.getSource() == null || doc.getSource().trim().isEmpty() ? doc.getFileName() : doc.getSource());
        row.put("content", "");
        row.put("snippet", "");
        row.put("parts", Integer.valueOf(0));
        row.put("createdAt", doc.getCreatedAt() == null ? null : doc.getCreatedAt().toString());
        row.put("documentHash", doc.getContentHash());
        row.put("version", doc.getVersion());
        row.put("effectiveAt", doc.getEffectiveAt() == null ? null : doc.getEffectiveAt().toString());
        row.put("pipelineVersion", doc.getPipelineVersion());
        row.put("uploadedBy", doc.getUploadedBy());
        addDocumentFields(row, doc);
        return row;
    }

    private static String knowledgeToken(Object item) {
        if (item == null) {
            return "";
        }
        if (item instanceof Number) {
            return Long.toString(((Number) item).longValue());
        }
        return String.valueOf(item).trim();
    }

    private static Map<String, Object> inboxRow(ChatLog log) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", log.getId());
        row.put("waUser", log.getWaUser());
        row.put("question", log.getQuestion());
        row.put("answer", log.getAnswer());
        row.put("emotion", log.getEmotion());
        String answerText = log.getAnswer() == null ? "" : log.getAnswer().trim();
        boolean system = com.clinicbot.service.MetaSystemEvent.isSystemRow(
                log.getQuestion(), log.getAnswer(), log.getOutcome());
        row.put("system", Boolean.valueOf(system));
        row.put("outcome", log.getOutcome());
        boolean pending = !system && answerText.isEmpty();
        row.put("pending", Boolean.valueOf(pending));
        row.put("unanswered", Boolean.valueOf(!system
                && (pending || CustomerMessageService.HELD_ANSWER.equals(answerText))));
        boolean staff = (log.getAnswer() != null && log.getAnswer().startsWith("[staff]"))
                || "[staff]".equals(log.getQuestion())
                || "staff".equals(log.getEmotion());
        row.put("staff", Boolean.valueOf(staff));
        row.put("cacheHit", Boolean.valueOf(log.isCacheHit()));
        row.put("tokens", Integer.valueOf(log.getTokensUsed()));
        row.put("deliveryStatus", log.getDeliveryStatus());
        row.put("deliveryError", com.clinicbot.service.MetaWhatsAppService.ownerDeliveryError(log.getDeliveryError()));
        String createdAt = log.getCreatedAt() == null ? null : log.getCreatedAt().toString();
        row.put("createdAt", createdAt);
        row.put("time", createdAt);
        row.put("at", createdAt);
        row.put("agentName", log.getChatbotAgentName());
        row.put("questionMediaKind", log.getQuestionMediaKind());
        row.put("questionTranscript", log.getQuestionTranscript());
        row.put("detectedLanguage", log.getDetectedLanguage());
        row.put("answerMediaKind", log.getAnswerMediaKind());
        row.put("answerTranscript", log.getAnswerTranscript());
        row.put("hasQuestionAudio", Boolean.valueOf(log.getQuestionAudioBase64() != null && !log.getQuestionAudioBase64().isEmpty()));
        row.put("hasAnswerAudio", Boolean.valueOf(log.getAnswerAudioBase64() != null && !log.getAnswerAudioBase64().isEmpty()));
        LeadViews.ratingFields(row, log);
        return row;
    }

    private static String text(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return "";
        }
        return String.valueOf(body.get(key)).trim();
    }

    private static Long longValue(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number) {
            return Long.valueOf(((Number) raw).longValue());
        }
        String token = String.valueOf(raw).trim();
        if (token.isEmpty()) {
            return null;
        }
        try {
            return Long.valueOf(token);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Choose an agent.");
        }
    }

    /** A new promo needs a start date after today. An end date is optional, and must be after the start. */
    static void requireFutureWindow(LocalDate starts, LocalDate ends, LocalDate today) {
        if (starts == null || !starts.isAfter(today)) {
            throw new IllegalArgumentException("Start date must be a future date.");
        }
        if (ends == null) {
            return;
        }
        if (!ends.isAfter(today)) {
            throw new IllegalArgumentException("End date must be a future date.");
        }
        if (!ends.isAfter(starts)) {
            throw new IllegalArgumentException("End date must be after the start date.");
        }
    }

    private static LocalDate date(String s) {
        if (s == null || s.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("Dates must be yyyy-mm-dd");
        }
    }
}
