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

    public WhatsAppInboundService(TenantService tenantService,
                                  MetaWhatsAppService metaWhatsAppService,
                                  CustomerMessageService customerMessageService) {
        this.tenantService = tenantService;
        this.metaWhatsAppService = metaWhatsAppService;
        this.customerMessageService = customerMessageService;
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
                        if ("text".equals(type)) {
                            processIncoming(phoneNumberId, from, message.path("text").path("body").asText(""));
                        } else if ("image".equals(type)) {
                            String caption = message.path("image").path("caption").asText("");
                            String text = caption.trim().isEmpty() ? "[image]" : "[image] " + caption.trim();
                            processIncoming(phoneNumberId, from, text);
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
        Tenant tenant = tenantService.requireByWhatsappTo(phoneNumberIdOrTo);
        final String phoneNumberId = resolvePhoneNumberId(tenant, phoneNumberIdOrTo);
        final String waUser = fromWaUser;
        return customerMessageService.handle(tenant, fromWaUser, text, new ReplySender() {
            @Override
            public void send(String message) {
                metaWhatsAppService.sendText(phoneNumberId, waUser, message);
            }
        }, "whatsapp");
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
}
