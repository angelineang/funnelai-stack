package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.domain.WaTemplate;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaTemplateRepository;
import com.clinicbot.service.CustomerMessageService.ReplySender;
import com.clinicbot.service.RagService.AskResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class WhatsAppInboundService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppInboundService.class);

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final TenantService tenantService;
    private final MetaWhatsAppService metaWhatsAppService;
    private final CustomerMessageService customerMessageService;
    private final TelemetryService telemetryService;
    private final WhatsAppVoiceService whatsAppVoiceService;
    private LeadRepository leadRepository;
    private CampaignService campaignService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCampaignService(CampaignService campaignService) {
        this.campaignService = campaignService;
    }
    private FacebookMessengerService facebookMessengerService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setLeadRepository(LeadRepository leadRepository) {
        this.leadRepository = leadRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setFacebookMessengerService(FacebookMessengerService facebookMessengerService) {
        this.facebookMessengerService = facebookMessengerService;
    }

    private WaTemplateRepository waTemplateRepository;
    private TenantRepository tenantRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWaTemplateRepository(WaTemplateRepository waTemplateRepository) {
        this.waTemplateRepository = waTemplateRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTenantRepository(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    private ChatLogRepository chatLogRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setChatLogRepository(ChatLogRepository chatLogRepository) {
        this.chatLogRepository = chatLogRepository;
    }

    private RecoveredChatMergeService recoveredChatMergeService;
    private VoiceNoteService voiceNoteService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setVoiceNoteService(VoiceNoteService voiceNoteService) {
        this.voiceNoteService = voiceNoteService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setRecoveredChatMergeService(RecoveredChatMergeService recoveredChatMergeService) {
        this.recoveredChatMergeService = recoveredChatMergeService;
    }

    /**
     * Reflect Meta's async receipt on the portal bubble matched by wamid.
     * Without this a reminder/reply Meta accepted then failed (locked
     * account, outside-window, bad number) still looked delivered.
     */
    void noteBubbleDelivery(String wamid, String state, String error) {
        if (chatLogRepository == null || wamid == null || wamid.isEmpty()) {
            return;
        }
        try {
            ChatLog row = chatLogRepository.findFirstByOutboundExternalId(wamid).orElse(null);
            if (row == null) {
                return;
            }
            if ("failed".equals(state)) {
                row.setDeliveryStatus("failed");
                row.setDeliveryError(MetaWhatsAppService.ownerDeliveryError(error));
                chatLogRepository.save(row);
            } else if (("delivered".equals(state) || "read".equals(state))
                    && !"failed".equals(row.getDeliveryStatus())) {
                row.setDeliveryStatus(state);
                row.setDeliveryError(null);
                chatLogRepository.save(row);
            }
        } catch (RuntimeException ex) {
            log.warn("Bubble delivery update failed wamid={}: {}", wamid, ex.getMessage());
        }
    }

    public WhatsAppInboundService(TenantService tenantService,
                                  MetaWhatsAppService metaWhatsAppService,
                                  CustomerMessageService customerMessageService,
                                  TelemetryService telemetryService,
                                  WhatsAppVoiceService whatsAppVoiceService) {
        this.tenantService = tenantService;
        this.metaWhatsAppService = metaWhatsAppService;
        this.customerMessageService = customerMessageService;
        this.telemetryService = telemetryService;
        this.whatsAppVoiceService = whatsAppVoiceService;
    }

    /** Dashboard last-sync stamp on real WhatsApp webhook activity, throttled to 5 minutes. */
    void noteWhatsappSync(String phoneNumberId) {
        if (phoneNumberId == null || phoneNumberId.trim().isEmpty()) return;
        try {
            Tenant tenant = tenantService.requireByWhatsappTo(phoneNumberId);
            java.time.Instant now = java.time.Instant.now();
            if (tenant.getWhatsappLastSyncAt() == null
                    || tenant.getWhatsappLastSyncAt().isBefore(now.minusSeconds(300))) {
                tenant.setWhatsappLastSyncAt(now);
                tenantService.save(tenant);
            }
        } catch (RuntimeException ex) {
            log.warn("WhatsApp last-sync stamp failed: {}", ex.getMessage());
        }
    }

    public void handleWebhookPayload(String rawJson) {
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            JsonNode entries = root.path("entry");
            if (!entries.isArray()) {
                return;
            }
            for (JsonNode entry : entries) {
                JsonNode changes = entry.path("changes");
                for (JsonNode change : changes) {
                    JsonNode value = change.path("value");
                    String phoneNumberId = value.path("metadata").path("phone_number_id").asText(null);
                    noteWhatsappSync(phoneNumberId);
                    String field = change.path("field").asText("");
                    if ("smb_message_echoes".equals(field)) {
                        handleSmbEchoes(phoneNumberId, value);
                        continue;
                    }
                    if ("history".equals(field)) {
                        handleHistory(phoneNumberId, value);
                        continue;
                    }
                    if ("smb_app_state_sync".equals(field)) {
                        handleStateSync(phoneNumberId, value);
                        continue;
                    }
                    if ("account_update".equals(field)) {
                        handleAccountUpdate(entry.path("id").asText(null), value);
                        continue;
                    }
                    if ("message_template_status_update".equals(field)) {
                        handleTemplateStatusUpdate(entry.path("id").asText(null), value);
                        continue;
                    }
                    if ("phone_number_quality_update".equals(field)) {
                        handleQualityUpdate(entry.path("id").asText(null), phoneNumberId, value);
                        continue;
                    }
                    handleStatuses(phoneNumberId, value.path("statuses"));
                    JsonNode messages = value.path("messages");
                    if (!messages.isArray() || messages.size() == 0) {
                        continue;
                    }
                    for (JsonNode message : messages) {
                        String type = message.path("type").asText();
                        // Username customers may omit from/wa_id entirely;
                        // identity is then the BSUID in from_user_id /
                        // from_logical_id / contacts[].user_id.
                        Identity identity = identityFor(message, value.path("contacts"));
                        if (identity == null) {
                            log.warn("WhatsApp webhook message without sender identity skipped type={}", type);
                            continue;
                        }
                        try {
                            JsonNode referral = message.path("referral");
                            if ("text".equals(type)) {
                                processIncoming(phoneNumberId, identity,
                                        message.path("text").path("body").asText(""));
                            } else if ("image".equals(type)) {
                                String caption = message.path("image").path("caption").asText("");
                                String text = caption.trim().isEmpty() ? "[image]" : "[image] " + caption.trim();
                                processIncoming(phoneNumberId, identity, text);
                            } else if ("audio".equals(type)) {
                                String mediaId = message.path("audio").path("id").asText("");
                                Tenant voiceTenant = tenantService.requireByWhatsappTo(phoneNumberId);
                                boolean configured = voiceNoteService == null
                                        || voiceNoteService.settings(voiceTenant).get("transcriptionConfigured").equals(Boolean.TRUE);
                                String heard = configured ? whatsAppVoiceService.transcript(mediaId) : "";
                                WhatsAppMedia media = whatsAppVoiceService.media(mediaId);
                                if (heard.isEmpty()) {
                                    noteUnheard(phoneNumberId, identity);
                                } else {
                                    AskResult result = processIncoming(phoneNumberId, identity, heard);
                                    if (voiceNoteService != null && media != null) {
                                        String sessionKey = resolveSessionKey(voiceTenant, identity);
                                        voiceNoteService.attachQuestion(voiceTenant, sessionKey,
                                                media.getBytes(), media.getMimeType(), heard);
                                        try {
                                            if (result != null && result.getAnswer() != null && !result.getAnswer().trim().isEmpty()) {
                                                voiceNoteService.botVoiceReply(voiceTenant, sessionKey, result.getAnswer());
                                            }
                                        } catch (RuntimeException ex) {
                                            log.warn("Bot voice reply failed: {}", ex.getMessage());
                                        }
                                    }
                                }
                            }
                            if (referral != null && referral.isObject()) {
                                captureReferral(phoneNumberId, identity, referral);
                            }
                        } catch (RuntimeException ex) {
                            // Reply may already be in Conversation UI (openTurn/closeTurn commit first).
                            log.error("WhatsApp inbound handled but outbound/reply failed phoneNumberId={} from={}: {}",
                                    phoneNumberId, identity.describe(), ex.getMessage(), ex);
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed parsing WhatsApp webhook", e);
        }
    }

    /**
     * Coexistence inbound: one clinic Meta number. Bot answers until handover;
     * then staff continue the same chat via FunnelAI / Meta (same phone_number_id).
     */
    public AskResult processIncoming(String phoneNumberIdOrTo, String fromWaUser, String text) {
        return processIncoming(phoneNumberIdOrTo, fromWaUser, text, null);
    }

    /** Parsed WhatsApp sender identity: phone and/or BSUID + username. */
    static final class Identity {
        final String phone;
        final String bsuid;
        final String username;
        final String profileName;

        Identity(String phone, String bsuid, String username, String profileName) {
            this.phone = phone;
            this.bsuid = bsuid;
            this.username = username;
            this.profileName = profileName;
        }

        String describe() {
            return phone != null ? phone : (username != null ? "@" + username : bsuid);
        }
    }

    static Identity identityFor(JsonNode message, JsonNode contacts) {
        JsonNode contact = null;
        if (contacts != null && contacts.isArray() && contacts.size() > 0) {
            contact = contacts.get(0);
            String from = message.path("from").asText("");
            String fromUserId = com.clinicbot.util.WhatsAppIdentity.first(
                    message.path("from_user_id").asText(null),
                    message.path("from_logical_id").asText(null));
            for (JsonNode candidate : contacts) {
                if ((!from.isEmpty() && from.equals(candidate.path("wa_id").asText("")))
                        || (fromUserId != null && (fromUserId.equals(candidate.path("user_id").asText(""))
                                || fromUserId.equals(candidate.path("logical_id").asText(""))))) {
                    contact = candidate;
                    break;
                }
            }
        }
        String phone = com.clinicbot.util.WhatsAppIdentity.first(
                message.path("from").asText(null),
                contact == null ? null : contact.path("wa_id").asText(null));
        String bsuid = com.clinicbot.util.WhatsAppIdentity.first(
                message.path("from_user_id").asText(null),
                message.path("from_logical_id").asText(null),
                message.path("from_parent_user_id").asText(null),
                contact == null ? null : contact.path("user_id").asText(null),
                contact == null ? null : contact.path("logical_id").asText(null),
                contact == null ? null : contact.path("parent_user_id").asText(null));
        String username = contact == null ? null
                : com.clinicbot.util.WhatsAppIdentity.first(
                        contact.path("profile").path("username").asText(null),
                        contact.path("username").asText(null));
        String profileName = contact == null ? null
                : com.clinicbot.util.WhatsAppIdentity.first(
                        contact.path("profile").path("name").asText(null), username);
        if (phone == null && bsuid == null) {
            return null;
        }
        return new Identity(phone, bsuid, username, profileName);
    }

    public AskResult processIncoming(String phoneNumberIdOrTo, Identity identity, String text) {
        Tenant tenant = tenantService.requireByWhatsappTo(phoneNumberIdOrTo);
        String sessionKey = resolveSessionKey(tenant, identity);
        // Reply target: phone when Meta shared it, else BSUID recipient.
        String replyTarget = identity.phone != null ? identity.phone : identity.bsuid;
        AskResult result = processIncoming(phoneNumberIdOrTo, sessionKey, text,
                identity.profileName, replyTarget);
        linkIdentity(tenant, sessionKey, identity);
        return result;
    }

    /**
     * Existing conversation wins: a lead already linked to this BSUID or
     * username keeps its session key, so username-only messages continue
     * the same CRM/Chatbot thread instead of starting a duplicate.
     */
    String resolveSessionKey(Tenant tenant, Identity identity) {
        if (leadRepository != null && identity.bsuid != null) {
            java.util.Optional<Lead> byBsuid =
                    leadRepository.findByTenantIdAndWaBsuid(tenant.getId(), identity.bsuid);
            if (byBsuid.isPresent()
                    && RecoveredChatMergeService.isWhatsAppLead(byBsuid.get())
                    && byBsuid.get().getWaUser() != null
                    && !byBsuid.get().getWaUser().trim().isEmpty()) {
                return byBsuid.get().getWaUser();
            }
        }
        if (leadRepository != null && identity.username != null) {
            java.util.Optional<Lead> byUsername = leadRepository
                    .findByTenantIdAndWaUsernameIgnoreCase(tenant.getId(), identity.username);
            if (byUsername.isPresent()
                    && RecoveredChatMergeService.isWhatsAppLead(byUsername.get())
                    && byUsername.get().getWaUser() != null
                    && !byUsername.get().getWaUser().trim().isEmpty()) {
                return byUsername.get().getWaUser();
            }
            // Backfill link: recovered/orphan-era lead (e.g. Darryl) whose
            // name prefixes the username, unique in the tenant, no BSUID yet.
            Lead match = null;
            int matches = 0;
            String username = identity.username.toLowerCase(java.util.Locale.ROOT);
            for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
                if (lead.getName() == null || lead.getWaBsuid() != null) {
                    continue;
                }
                String first = lead.getName().trim().toLowerCase(java.util.Locale.ROOT)
                        .split("\\s+")[0];
                if (first.length() >= 3 && username.startsWith(first)
                        && "whatsapp".equalsIgnoreCase(
                                lead.getChannel() == null ? "whatsapp" : lead.getChannel())) {
                    match = lead;
                    matches++;
                }
            }
            if (matches == 1 && match != null && match.getWaUser() != null
                    && !match.getWaUser().trim().isEmpty()) {
                return match.getWaUser();
            }
        }
        return identity.phone != null ? identity.phone : identity.bsuid;
    }

    /**
     * Click-to-WhatsApp ad referral (first-touch): source_id is the ad id,
     * ctwa_clid is the click id Meta CAPI needs. Only fills blanks.
     */
    void captureReferral(String phoneNumberId, Identity identity, JsonNode referral) {
        if (leadRepository == null || referral == null || !referral.isObject()) return;
        try {
            Tenant tenant = tenantService.requireByWhatsappTo(phoneNumberId);
            String sessionKey = resolveSessionKey(tenant, identity);
            Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), sessionKey).orElse(null);
            if (lead == null) return;
            java.util.Map<String, Object> data = new java.util.LinkedHashMap<String, Object>();
            data.put("ad_platform", "meta");
            data.put("ad_id", referral.path("source_id").asText(""));
            data.put("ad_campaign", referral.path("headline").asText(""));
            data.put("ctwa_clid", referral.path("ctwa_clid").asText(""));
            if (IntegrationService.applyAttribution(lead, data)) {
                if (lead.getReferralSource() == null || lead.getReferralSource().trim().isEmpty()) {
                    lead.setReferralSource("Click-to-WhatsApp ad");
                }
                leadRepository.save(lead);
            }
        } catch (RuntimeException ex) {
            log.warn("WhatsApp referral capture failed: {}", ex.getMessage());
        }
    }

    private void linkIdentity(Tenant tenant, String sessionKey, Identity identity) {
        if (leadRepository == null || (identity.bsuid == null && identity.username == null)) {
            return;
        }
        try {
            Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), sessionKey)
                    .orElse(null);
            if (lead == null || !RecoveredChatMergeService.isWhatsAppLead(lead)) {
                return;
            }
            boolean changed = false;
            if (identity.bsuid != null && !identity.bsuid.equals(lead.getWaBsuid())) {
                lead.setWaBsuid(identity.bsuid);
                changed = true;
            }
            if (identity.username != null && !identity.username.equals(lead.getWaUsername())) {
                lead.setWaUsername(identity.username);
                changed = true;
            }
            if (changed) {
                if (lead.getChannel() == null || lead.getChannel().trim().isEmpty()) {
                    lead.setChannel("whatsapp");
                }
                leadRepository.save(lead);
            }
            // Fold the pre-username recovered thread ("Unknown customer")
            // into this lead now that BSUID/@username are linked, so the
            // old Not-delivered bubble retries to the BSUID recipient.
            if (recoveredChatMergeService != null) {
                recoveredChatMergeService.mergeRecoveredInto(lead);
            }
        } catch (RuntimeException ex) {
            log.warn("WhatsApp identity link failed for {}: {}", sessionKey, ex.getMessage());
        }
    }

    public AskResult processIncoming(String phoneNumberIdOrTo, String fromWaUser, String text, String profileName) {
        return processIncoming(phoneNumberIdOrTo, fromWaUser, text, profileName, fromWaUser);
    }

    AskResult processIncoming(String phoneNumberIdOrTo, String fromWaUser, String text,
                              String profileName, String replyTarget) {
        if (fromWaUser == null || fromWaUser.trim().isEmpty()) {
            throw new IllegalArgumentException("WhatsApp sender identity (from) is required");
        }
        fromWaUser = fromWaUser.trim();
        Tenant tenant = tenantService.requireByWhatsappTo(phoneNumberIdOrTo);
        final String phoneNumberId = resolvePhoneNumberId(tenant, phoneNumberIdOrTo);
        final String waUser = replyTarget == null ? fromWaUser : replyTarget;
        telemetryService.recordInbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.inbound",
                phoneNumberId,
                "{\"from\":\"" + safe(fromWaUser) + "\",\"preview\":\""
                        + safe(TelemetryService.preview(text, 160)) + "\"}",
                tenant.getId(), tenant.getCode(), 200);
        if (campaignService != null) {
            // STOP/START opt keywords are honoured instantly and never reach the bot.
            String optReply = campaignService.handleOptKeyword(tenant, fromWaUser, text);
            if (optReply != null) {
                metaWhatsAppService.sendText(phoneNumberId, waUser, optReply);
                return new AskResult(optReply, "neutral", false, 0, false);
            }
            // Reply to the bot's opt-in / birthday question (YES/NO, birthday date).
            String consentReply = campaignService.handleConsentReply(tenant, fromWaUser, text);
            if (consentReply != null) {
                metaWhatsAppService.sendText(phoneNumberId, waUser, consentReply);
                return new AskResult(consentReply, "neutral", false, 0, false);
            }
            // Credit a campaign reply (first inbound within 30 days of the send).
            try {
                campaignService.noteInboundReply(tenant, fromWaUser);
            } catch (RuntimeException ex) {
                log.warn("Campaign reply tracking failed for {}: {}", fromWaUser, ex.getMessage());
            }
        }
        AskResult result = customerMessageService.handle(tenant, fromWaUser, text, new ReplySender() {
            @Override
            public String send(String message) {
                return metaWhatsAppService.sendText(phoneNumberId, waUser, message);
            }
        }, "whatsapp", profileName);
        // After a booking reply, ask once for WhatsApp opt-in + birthday.
        if (campaignService != null && result != null) {
            try {
                String ask = campaignService.maybeAskOptIn(tenant, fromWaUser, result.getAnswer());
                if (ask != null) {
                    metaWhatsAppService.sendText(phoneNumberId, waUser, ask);
                }
            } catch (RuntimeException ex) {
                log.warn("Opt-in ask failed for {}: {}", fromWaUser, ex.getMessage());
            }
        }
        return result;
    }

    /** The voice note arrived, but no words could be heard. Ask them to type it. */
    private void noteUnheard(String phoneNumberIdOrTo, Identity identity) {
        Tenant tenant = tenantService.requireByWhatsappTo(phoneNumberIdOrTo);
        final String phoneNumberId = resolvePhoneNumberId(tenant, phoneNumberIdOrTo);
        final String fromWaUser = resolveSessionKey(tenant, identity);
        final String waUser = identity.phone != null ? identity.phone : identity.bsuid;
        String profileName = identity.profileName;
        telemetryService.recordInbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.inbound",
                phoneNumberId,
                "{\"from\":\"" + safe(fromWaUser) + "\",\"preview\":\"(voice message)\"}",
                tenant.getId(), tenant.getCode(), 200);
        customerMessageService.replyUnheardVoice(tenant, fromWaUser, new ReplySender() {
            @Override
            public String send(String message) {
                return metaWhatsAppService.sendText(phoneNumberId, waUser, message);
            }
        }, "whatsapp", profileName);
        linkIdentity(tenant, fromWaUser, identity);
    }

    /**
     * Delivery receipts Meta posts after a send: sent / delivered / read / failed.
     * A failure (for example 131031, business account locked) means the reply shown
     * in Antcore never reached WhatsApp, so log it loudly and record it in telemetry
     * instead of dropping the payload. Successful receipts are only debug-logged so
     * they do not flood telemetry with three rows per message.
     */
    private void handleStatuses(String phoneNumberId, JsonNode statuses) {
        if (statuses == null || !statuses.isArray()) {
            return;
        }
        for (JsonNode status : statuses) {
            String state = status.path("status").asText("");
            String wamid = status.path("id").asText("");
            String recipient = com.clinicbot.util.WhatsAppIdentity.first(
                    status.path("recipient_id").asText(null),
                    status.path("recipient_user_id").asText(null),
                    status.path("recipient_logical_id").asText(null));
            if (recipient == null) recipient = "";
            if (campaignService != null) {
                try {
                    campaignService.noteStatus(wamid, state,
                            "failed".equals(state) ? statusError(status) : null);
                } catch (RuntimeException ex) {
                    log.warn("Campaign status tracking failed wamid={}: {}", wamid, ex.getMessage());
                }
            }
            if (!"failed".equals(state)) {
                noteBubbleDelivery(wamid, state, null);
                log.debug("WhatsApp delivery status={} wamid={} phoneNumberId={} to={}",
                        state, wamid, phoneNumberId, recipient);
                continue;
            }
            String error = statusError(status);
            noteBubbleDelivery(wamid, state, error);
            log.error("WhatsApp delivery FAILED phoneNumberId={} to={} wamid={} error={}",
                    phoneNumberId, recipient, wamid, error);
            Tenant tenant = null;
            try {
                tenant = tenantService.requireByWhatsappTo(phoneNumberId);
            } catch (RuntimeException ex) {
                log.warn("WhatsApp delivery failure for unknown phoneNumberId={}: {}",
                        phoneNumberId, ex.getMessage());
            }
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.deliveryFailed",
                    phoneNumberId == null ? "" : phoneNumberId,
                    "{\"status\":\"failed\",\"wamid\":\"" + safe(wamid)
                            + "\",\"to\":\"" + safe(recipient)
                            + "\",\"error\":\"" + safe(error) + "\"}",
                    tenant == null ? null : tenant.getId(),
                    tenant == null ? null : tenant.getCode(), 502);
        }
    }

    /** "(#131031) Business Account locked — Business account has been locked." */
    static String statusError(JsonNode status) {
        JsonNode errors = status.path("errors");
        if (!errors.isArray() || errors.size() == 0) {
            return "no error detail from Meta";
        }
        JsonNode err = errors.get(0);
        StringBuilder out = new StringBuilder();
        int code = err.path("code").asInt(0);
        if (code != 0) {
            out.append("(#").append(code).append(") ");
        }
        String title = err.path("title").asText("");
        if (title.isEmpty()) {
            title = err.path("message").asText("");
        }
        out.append(title);
        String details = err.path("error_data").path("details").asText("");
        if (!details.isEmpty() && !details.equals(title)) {
            out.append(" \u2014 ").append(details);
        }
        return out.toString().trim();
    }

    // ---- Coexistence (WhatsApp Business app + Cloud API, same number) ----

    /** Staff replied from the phone app: mirror into Chatbot, pause bot. Never reply. */
    void handleSmbEchoes(String phoneNumberId, JsonNode value) {
        Tenant tenant = tenantOrNull(phoneNumberId);
        if (tenant == null) return;
        for (JsonNode echo : value.path("message_echoes")) {
            String to = com.clinicbot.util.WhatsAppIdentity.first(
                    echo.path("to").asText(null), echo.path("to_user_id").asText(null));
            String body = echoBody(echo);
            if (to == null || body == null) continue;
            Lead lead = ensureLead(tenant, to, null);
            storeCoexistenceLine(tenant, to, true, body, echo.path("id").asText(null),
                    echo.path("timestamp").asText(null));
            // Staff stepped in from the app: bot pauses until handback in portal.
            lead.setHandover(Boolean.TRUE);
            lead.setHandoverReason("whatsapp_app");
            lead.setHandoverAt(java.time.Instant.now());
            lead.setLastMessageAt(java.time.Instant.now());
            if (leadRepository != null) leadRepository.save(lead);
        }
    }

    /** One-time history import (up to ~6 months). Store only, never reply. */
    void handleHistory(String phoneNumberId, JsonNode value) {
        Tenant tenant = tenantOrNull(phoneNumberId);
        if (tenant == null) return;
        String business = value.path("metadata").path("display_phone_number").asText("");
        int stored = 0;
        for (JsonNode thread : value.path("history")) {
            String customer = com.clinicbot.util.WhatsAppIdentity.first(
                    thread.path("id").asText(null),
                    thread.path("wa_id").asText(null));
            for (JsonNode msg : thread.path("messages")) {
                if (stored >= 500) break;
                String from = msg.path("from").asText("");
                String to = msg.path("to").asText("");
                boolean staff = !business.isEmpty() && business.replaceAll("[^0-9]", "")
                        .equals(from.replaceAll("[^0-9]", ""));
                String peer = customer != null ? customer : (staff ? to : from);
                String body = echoBody(msg);
                if (peer == null || peer.isEmpty() || body == null) continue;
                ensureLead(tenant, peer, null);
                if (storeCoexistenceLine(tenant, peer, staff, body,
                        msg.path("id").asText(null), msg.path("timestamp").asText(null))) {
                    stored++;
                }
            }
        }
        log.info("Coexistence history import tenant={} stored={}", tenant.getCode(), stored);
    }

    /** Contacts from the phone app. Create/name leads only, never message them. */
    void handleStateSync(String phoneNumberId, JsonNode value) {
        Tenant tenant = tenantOrNull(phoneNumberId);
        if (tenant == null) return;
        for (JsonNode item : value.path("state_sync")) {
            JsonNode contact = item.path("contact");
            String phone = com.clinicbot.util.WhatsAppIdentity.first(
                    contact.path("phone_number").asText(null),
                    contact.path("wa_id").asText(null));
            if (phone == null) continue;
            String name = contact.path("full_name").asText(null);
            ensureLead(tenant, phone, name);
        }
    }

    private Tenant tenantByWabaOrNull(String wabaId) {
        if (tenantRepository == null || wabaId == null || wabaId.trim().isEmpty()) return null;
        try {
            return tenantRepository.findByMetaWabaId(wabaId.trim()).orElse(null);
        } catch (RuntimeException ex) {
            log.warn("WhatsApp webhook tenant lookup by WABA failed: {}", ex.getMessage());
            return null;
        }
    }

    /** account_update: surface restriction/ban plainly on WhatsApp setup; never reply. */
    void handleAccountUpdate(String wabaId, JsonNode value) {
        String event = value.path("event").asText("");
        log.warn("WhatsApp account_update waba={} event={} phone={}", wabaId, event,
                value.path("phone_number").asText(""));
        String upper = event.toUpperCase();
        if (upper.contains("BAN") || upper.contains("RESTRICT") || upper.contains("DISABLE")) {
            Tenant tenant = tenantByWabaOrNull(wabaId);
            if (tenant != null) {
                tenant.setMetaLastError("Meta restricted this WhatsApp account (" + event
                        + "). Check WhatsApp Manager / Business Support, then tap Retry setup.");
                tenantService.save(tenant);
            }
        }
    }

    /** message_template_status_update: keep local template status in step with Meta. */
    void handleTemplateStatusUpdate(String wabaId, JsonNode value) {
        String event = value.path("event").asText("");
        String name = value.path("message_template_name").asText("");
        String language = value.path("message_template_language").asText("en");
        log.info("WhatsApp template status waba={} name={} lang={} event={}",
                wabaId, name, language, event);
        Tenant tenant = tenantByWabaOrNull(wabaId);
        if (tenant == null || waTemplateRepository == null || name.isEmpty() || event.isEmpty()) return;
        WaTemplate row = waTemplateRepository
                .findByTenantIdAndNameAndLanguage(tenant.getId(), name, language).orElse(null);
        if (row != null && !event.equalsIgnoreCase(row.getStatus())) {
            row.setStatus(event.toUpperCase());
            row.setSyncedAt(java.time.Instant.now());
            waTemplateRepository.save(row);
        }
    }

    /** phone_number_quality_update: warn plainly when Meta flags/restricts quality. */
    void handleQualityUpdate(String wabaId, String phoneNumberId, JsonNode value) {
        String event = value.path("event").asText("");
        log.warn("WhatsApp quality update waba={} event={} display={} limit={}", wabaId, event,
                value.path("display_phone_number").asText(""),
                value.path("current_limit").asText(""));
        String upper = event.toUpperCase();
        if (upper.contains("FLAGGED") || upper.contains("RESTRICT") || upper.contains("DOWNGRADE")) {
            Tenant tenant = phoneNumberId != null ? tenantOrNull(phoneNumberId) : null;
            if (tenant == null) tenant = tenantByWabaOrNull(wabaId);
            if (tenant != null) {
                tenant.setMetaLastError("Meta flagged this number's quality (" + event
                        + "). Sending may be limited — check WhatsApp Manager quality rating.");
                tenantService.save(tenant);
            }
        }
    }

    private Tenant tenantOrNull(String phoneNumberId) {
        try {
            return tenantService.requireByWhatsappTo(phoneNumberId);
        } catch (RuntimeException ex) {
            log.warn("Coexistence webhook for unknown phoneNumberId={}", phoneNumberId);
            return null;
        }
    }

    private Lead ensureLead(Tenant tenant, String waUser, String name) {
        Lead lead = leadRepository == null ? null
                : leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        if (lead == null) {
            lead = new Lead();
            lead.setTenantId(tenant.getId());
            lead.setWaUser(waUser);
            lead.setChannel("whatsapp");
            if (com.clinicbot.util.PhoneNumbers.canonical(waUser) != null) {
                lead.setPhone(waUser);
            }
        }
        if (name != null && !name.trim().isEmpty()
                && (lead.getName() == null || lead.getName().trim().isEmpty())) {
            lead.setName(name.trim());
        }
        if (leadRepository != null) lead = leadRepository.save(lead);
        return lead;
    }

    /** Dedupe by wamid (external + outbound). Returns true when stored. */
    boolean storeCoexistenceLine(Tenant tenant, String waUser, boolean staff,
                                 String body, String wamid, String timestamp) {
        if (chatLogRepository == null || body == null || body.trim().isEmpty()) return false;
        if (wamid != null && !wamid.isEmpty()
                && (chatLogRepository.existsByTenantIdAndExternalId(tenant.getId(), wamid)
                    || chatLogRepository.findFirstByOutboundExternalId(wamid).isPresent())) {
            return false;
        }
        ChatLog row = new ChatLog();
        row.setTenantId(tenant.getId());
        row.setWaUser(waUser);
        if (staff) {
            row.setQuestion("[staff]");
            row.setAnswer("[staff] " + body.trim());
            row.setEmotion("staff");
            row.setDeliveryStatus("sent");
            if (wamid != null && !wamid.isEmpty()) row.setOutboundExternalId(wamid);
        } else {
            row.setQuestion(body.trim());
            row.setAnswer("[held]");
            row.setEmotion("neutral");
            if (wamid != null && !wamid.isEmpty()) row.setExternalId(wamid);
        }
        row.setOutcome("coexistence");
        try {
            if (timestamp != null && !timestamp.isEmpty()) {
                row.setCreatedAt(java.time.Instant.ofEpochSecond(Long.parseLong(timestamp)));
            }
        } catch (RuntimeException ignored) { }
        chatLogRepository.save(row);
        return true;
    }

    static String echoBody(JsonNode msg) {
        String type = msg.path("type").asText("");
        if ("text".equals(type)) {
            String body = msg.path("text").path("body").asText("");
            return body.trim().isEmpty() ? null : body;
        }
        if (type.isEmpty()) return null;
        String caption = msg.path(type).path("caption").asText("");
        return "[" + type + "]" + (caption.trim().isEmpty() ? "" : " " + caption.trim());
    }

    private static String safe(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "'");
    }

    /**
     * After staff hands back to the bot, answer the customer line that was held
     * during handover — on the customer's own channel. This used to always
     * send via WhatsApp, so a Messenger customer's PSID was sent to WhatsApp
     * and rejected (#131030). A PSID/IGSID never goes to WhatsApp now.
     */
    public AskResult answerHeldAfterHandback(Tenant tenant, String waUser) {
        if (tenant == null || waUser == null || waUser.trim().isEmpty()) {
            return null;
        }
        final String to = waUser.trim();
        Lead lead = leadRepository == null || tenant.getId() == null ? null
                : leadRepository.findByTenantIdAndWaUser(tenant.getId(), to).orElse(null);
        final String channel = ChannelRouting.resolve(lead, to);
        if (channel == null) {
            throw new IllegalStateException(
                    "Cannot tell which channel this customer is on, so the held reply was not sent.");
        }
        final Tenant owner = tenant;
        return customerMessageService.answerHeldAfterHandback(tenant, to, new ReplySender() {
            @Override
            public String send(String message) {
                if (ChannelRouting.FACEBOOK.equals(channel)) {
                    return facebookMessengerService.sendToCompany(owner, to, message);
                }
                if (ChannelRouting.INSTAGRAM.equals(channel)) {
                    return facebookMessengerService.sendToInstagram(owner, to, message);
                }
                if (ChannelRouting.WHATSAPP.equals(channel)) {
                    return metaWhatsAppService.sendText(resolvePhoneNumberId(owner, null), to, message);
                }
                if (ChannelRouting.WEBSITE.equals(channel)) {
                    return "web";
                }
                throw new IllegalStateException("Held reply not sent on channel " + channel);
            }
        }, channel);
    }

    /** Meta {@code value.contacts[].profile.name} for this sender, when present. */
    static String profileNameFor(JsonNode contacts, String fromWaUser) {
        if (contacts == null || !contacts.isArray() || fromWaUser == null) {
            return null;
        }
        for (JsonNode contact : contacts) {
            String waId = contact.path("wa_id").asText("");
            if (!fromWaUser.equals(waId)) {
                continue;
            }
            String name = contact.path("profile").path("name").asText(null);
            if (name != null && !name.trim().isEmpty()) {
                return name.trim();
            }
        }
        return null;
    }

    /**
     * Prefer the webhook {@code phone_number_id} (the number that received the message)
     * so outbound uses the same Cloud API line. Fall back to the company Connect id.
     */
    private String resolvePhoneNumberId(Tenant tenant, String inboundId) {
        if (inboundId != null && !inboundId.trim().isEmpty()) {
            return inboundId.trim();
        }
        if (tenant.getMetaPhoneNumberId() != null && !tenant.getMetaPhoneNumberId().trim().isEmpty()) {
            return tenant.getMetaPhoneNumberId().trim();
        }
        return tenant.getWhatsappFrom();
    }
}
