package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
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
    private final SubscriptionBillingService subscriptionBillingService;
    private final LeadConversionService leadConversionService;
    private final RagService ragService;
    private final MetaWhatsAppService metaWhatsAppService;
    private final LocaleService localeService;

    public WhatsAppInboundService(TenantService tenantService,
                                  SubscriptionBillingService subscriptionBillingService,
                                  LeadConversionService leadConversionService,
                                  RagService ragService,
                                  MetaWhatsAppService metaWhatsAppService,
                                  LocaleService localeService) {
        this.tenantService = tenantService;
        this.subscriptionBillingService = subscriptionBillingService;
        this.leadConversionService = leadConversionService;
        this.ragService = ragService;
        this.metaWhatsAppService = metaWhatsAppService;
        this.localeService = localeService;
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

    public AskResult processIncoming(String phoneNumberIdOrTo, String fromWaUser, String text) {
        Tenant tenant = tenantService.requireByWhatsappTo(phoneNumberIdOrTo);
        if (!subscriptionBillingService.canUseBot(tenant)) {
            String msg = localeService.msg("billing.past_due", tenant.getLocale());
            metaWhatsAppService.sendText(resolvePhoneNumberId(tenant, phoneNumberIdOrTo), fromWaUser, msg);
            throw new IllegalStateException("Subscription inactive for tenant " + tenant.getCode());
        }

        leadConversionService.touchLead(tenant, fromWaUser, text);
        AskResult result = ragService.ask(tenant, fromWaUser, text);

        String answer = result.getAnswer();
        if (result.isLowConfidence()) {
            answer = answer + "\n\n" + localeService.msg("bot.fallback", tenant.getLocale());
        }
        metaWhatsAppService.sendText(resolvePhoneNumberId(tenant, phoneNumberIdOrTo), fromWaUser, answer);
        return result;
    }

    private String resolvePhoneNumberId(Tenant tenant, String inboundId) {
        if (tenant.getMetaPhoneNumberId() != null && !tenant.getMetaPhoneNumberId().trim().isEmpty()) {
            return tenant.getMetaPhoneNumberId();
        }
        return inboundId;
    }
}
