package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatbotAgent;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.RagService.AskResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class WhatsAppInboundService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppInboundService.class);

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final TenantService tenantService;
    private final SubscriptionBillingService subscriptionBillingService;
    private final LeadConversionService leadConversionService;
    private final ConversationService conversationService;
    private final RagService ragService;
    private final MetaWhatsAppService metaWhatsAppService;
    private final LocaleService localeService;
    private final IntakeSettingsService intakeSettings;

    public WhatsAppInboundService(TenantService tenantService,
                                  SubscriptionBillingService subscriptionBillingService,
                                  LeadConversionService leadConversionService,
                                  ConversationService conversationService,
                                  RagService ragService,
                                  MetaWhatsAppService metaWhatsAppService,
                                  LocaleService localeService,
                                  IntakeSettingsService intakeSettings) {
        this.tenantService = tenantService;
        this.subscriptionBillingService = subscriptionBillingService;
        this.leadConversionService = leadConversionService;
        this.conversationService = conversationService;
        this.ragService = ragService;
        this.metaWhatsAppService = metaWhatsAppService;
        this.localeService = localeService;
        this.intakeSettings = intakeSettings;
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
                    JsonNode messages = value.path("messages");
                    if (!messages.isArray() || messages.size() == 0) {
                        continue;
                    }
                    for (JsonNode message : messages) {
                        if (!"text".equals(message.path("type").asText())) {
                            continue;
                        }
                        String from = message.path("from").asText();
                        String text = message.path("text").path("body").asText("");
                        processIncoming(phoneNumberId, from, text);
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
        Tenant tenant = tenantService.requireByWhatsappTo(phoneNumberIdOrTo);
        String phoneNumberId = resolvePhoneNumberId(tenant, phoneNumberIdOrTo);
        String replyLocale = localeService.replyLocale(text, tenant.getLocale());

        if (!subscriptionBillingService.canUseBot(tenant)) {
            String msg = localeService.msg("billing.past_due", tenant.getLocale());
            metaWhatsAppService.sendText(phoneNumberId, fromWaUser, msg);
            throw new IllegalStateException("Subscription inactive for tenant " + tenant.getCode());
        }

        boolean alreadyHandover = leadConversionService.isHandover(tenant.getId(), fromWaUser);
        Lead lead = leadConversionService.touchLead(tenant, fromWaUser, text);
        String emotion = ragService.emotionOf(tenant, text);
        if (lead.getIntakePending() != null) {
            lead = intakeSettings.storePendingAnswer(lead, text);
        }
        lead = conversationService.enrichLead(tenant, lead, text, emotion);

        // Already handed over: store inbound only; do not sales-reply on the clinic number.
        if (alreadyHandover) {
            ragService.logOnly(tenant, fromWaUser, text, "", emotion);
            conversationService.notifyStaff(tenant,
                    "New message while handover (" + safe(lead.getHandoverReason()) + ") from "
                            + fromWaUser + ": " + trimAlert(text));
            return AskResult.paused("", emotion, lead);
        }

        String handoverReason = intakeSettings.detect(tenant, text, emotion);
        if (handoverReason != null) {
            lead = conversationService.markHandover(tenant, lead, handoverReason);
            String customerMsg = conversationService.customerHandoverMessage(tenant, handoverReason, replyLocale);
            ragService.logOnly(tenant, fromWaUser, text, customerMsg, emotion);
            try {
                metaWhatsAppService.sendText(phoneNumberId, fromWaUser, customerMsg);
            } catch (RuntimeException e) {
                log.warn("Handover customer message failed for {}: {}", fromWaUser, e.getMessage());
            }
            conversationService.notifyStaff(tenant,
                    "Handover (" + handoverReason + ") for " + fromWaUser + " on " + tenant.getCode()
                            + ". Continue this chat from FunnelAI on the clinic WhatsApp number. Message: "
                            + trimAlert(text));
            return AskResult.paused(customerMsg, emotion, lead);
        }

        if (intakeSettings.shouldCollect(tenant, lead, text, leadConversionService.qualifier())) {
            IntakeSettingsService.Question next = intakeSettings.nextMissing(tenant, lead);
            if (next != null) {
                String question = intakeLine(tenant, next, replyLocale);
                lead = intakeSettings.remember(lead, next.field);
                ragService.logOnly(tenant, fromWaUser, text, question, emotion);
                metaWhatsAppService.sendText(phoneNumberId, fromWaUser, question);
                return AskResult.fromLead(question, emotion, false, 0, false, lead);
            }
        }

        // Profile fields were already applied in enrichLead; booking sync reads from the lead.
        BookingRequest booking = conversationService.syncBooking(tenant, lead, text, null);
        List<Promotion> activePromos = conversationService.activePromotions(tenant);
        boolean asksPromo = conversationService.asksPromo(text);

        ChatbotAgent agent = conversationService.agentForInbound(tenant, lead);
        if (agent == null) {
            ragService.logOnly(tenant, fromWaUser, text, "", emotion);
            return AskResult.fromLead("", emotion, false, 0, false, lead);
        }
        String answerLocale = ChatbotAgentService.agentLocale(agent, replyLocale);

        // Exact promo check line when customer asks and nothing is verified.
        if (asksPromo && activePromos.isEmpty()) {
            String line = conversationService.promoCheckLine(tenant, answerLocale);
            ragService.logOnly(tenant, fromWaUser, text, line, emotion);
            metaWhatsAppService.sendText(phoneNumberId, fromWaUser, line);
            return AskResult.fromLead(line, emotion, false, 0, false, lead);
        }

        boolean bookingInPlay = booking != null
                && (BookingRequest.COLLECTING.equals(booking.getStatus())
                || BookingRequest.SENT_TO_RECEPTIONIST.equals(booking.getStatus()));
        boolean allowCache = !conversationService.skipCache(asksPromo, bookingInPlay, lead);
        String extra = conversationService.buildExtraInstructions(
                tenant, lead, booking, activePromos, asksPromo, answerLocale);

        AskResult result = ragService.ask(tenant, fromWaUser, text, extra, allowCache, agent);
        String answer = result.getAnswer();
        if (booking != null && BookingRequest.SENT_TO_RECEPTIONIST.equals(booking.getStatus())
                && answer != null && !answer.contains("confirm")) {
            // Reinforce non-confirmation if model drifted; still prefer model answer.
        }
        if (result.isLowConfidence()) {
            answer = answer + "\n\n" + localeService.msg("bot.fallback", answerLocale);
        }
        metaWhatsAppService.sendText(phoneNumberId, fromWaUser, answer);
        return AskResult.fromLead(answer, result.getEmotion(), result.isCacheHit(),
                result.getTokensUsed(), result.isLowConfidence(), lead);
    }

    /**
     * Default intake questions have translations. A label saved by the clinic is sent as written.
     */
    private String intakeLine(Tenant tenant, IntakeSettingsService.Question question, String replyLocale) {
        if (question == null || question.label == null) {
            return "";
        }
        if (tenant.getIntakeQuestions() != null && !tenant.getIntakeQuestions().trim().isEmpty()) {
            return question.label;
        }
        String key = "intake." + question.field;
        String translated = localeService.msg(key, replyLocale);
        if (translated == null || translated.equals(key)) {
            return question.label;
        }
        return translated;
    }

    private String resolvePhoneNumberId(Tenant tenant, String inboundId) {
        if (tenant.getMetaPhoneNumberId() != null && !tenant.getMetaPhoneNumberId().trim().isEmpty()) {
            return tenant.getMetaPhoneNumberId();
        }
        if (inboundId != null && !inboundId.trim().isEmpty()) {
            return inboundId;
        }
        return tenant.getWhatsappFrom();
    }

    private static String trimAlert(String text) {
        if (text == null) {
            return "";
        }
        String t = text.trim();
        return t.length() > 200 ? t.substring(0, 200) + "…" : t;
    }

    private static String safe(String s) {
        return s == null || s.trim().isEmpty() ? "-" : s.trim();
    }
}
