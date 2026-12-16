package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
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
                        String type = message.path("type").asText();
                        String from = message.path("from").asText();
                        String profileName = profileNameFor(value.path("contacts"), from);
                        try {
                            if ("text".equals(type)) {
                                processIncoming(phoneNumberId, from, message.path("text").path("body").asText(""), profileName);
                            } else if ("image".equals(type)) {
                                String caption = message.path("image").path("caption").asText("");
                                String text = caption.trim().isEmpty() ? "[image]" : "[image] " + caption.trim();
                                processIncoming(phoneNumberId, from, text, profileName);
                            } else if ("audio".equals(type)) {
                                String heard = whatsAppVoiceService.transcript(message.path("audio").path("id").asText(""));
                                if (heard.isEmpty()) {
                                    noteUnheard(phoneNumberId, from, profileName);
                                } else {
                                    processIncoming(phoneNumberId, from, heard, profileName);
                                }
                            }
                        } catch (RuntimeException ex) {
                            // Reply may already be in Conversation UI (openTurn/closeTurn commit first).
                            log.error("WhatsApp inbound handled but outbound/reply failed phoneNumberId={} from={}: {}",
                                    phoneNumberId, from, ex.getMessage(), ex);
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

    public AskResult processIncoming(String phoneNumberIdOrTo, String fromWaUser, String text, String profileName) {
        Tenant tenant = tenantService.requireByWhatsappTo(phoneNumberIdOrTo);
        final String phoneNumberId = resolvePhoneNumberId(tenant, phoneNumberIdOrTo);
        final String waUser = fromWaUser;
        telemetryService.recordInbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.inbound",
                phoneNumberId,
                "{\"from\":\"" + safe(fromWaUser) + "\",\"preview\":\""
                        + safe(TelemetryService.preview(text, 160)) + "\"}",
                tenant.getId(), tenant.getCode(), 200);
        return customerMessageService.handle(tenant, fromWaUser, text, new ReplySender() {
            @Override
            public void send(String message) {
                metaWhatsAppService.sendText(phoneNumberId, waUser, message);
            }
        }, "whatsapp", profileName);
    }

    /** The voice note arrived, but no words could be heard. Ask them to type it. */
    private void noteUnheard(String phoneNumberIdOrTo, String fromWaUser, String profileName) {
        Tenant tenant = tenantService.requireByWhatsappTo(phoneNumberIdOrTo);
        final String phoneNumberId = resolvePhoneNumberId(tenant, phoneNumberIdOrTo);
        final String waUser = fromWaUser;
        telemetryService.recordInbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.inbound",
                phoneNumberId,
                "{\"from\":\"" + safe(fromWaUser) + "\",\"preview\":\"(voice message)\"}",
                tenant.getId(), tenant.getCode(), 200);
        customerMessageService.replyUnheardVoice(tenant, fromWaUser, new ReplySender() {
            @Override
            public void send(String message) {
                metaWhatsAppService.sendText(phoneNumberId, waUser, message);
            }
        }, "whatsapp", profileName);
    }

    private static String safe(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "'");
    }

    /** After staff hands back to the bot, answer the customer line that was held during handover. */
    public AskResult answerHeldAfterHandback(Tenant tenant, String waUser) {
        if (tenant == null || waUser == null || waUser.trim().isEmpty()) {
            return null;
        }
        final String phoneNumberId = resolvePhoneNumberId(tenant, null);
        final String to = waUser.trim();
        return customerMessageService.answerHeldAfterHandback(tenant, to, new ReplySender() {
            @Override
            public void send(String message) {
                metaWhatsAppService.sendText(phoneNumberId, to, message);
            }
        }, "whatsapp");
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
