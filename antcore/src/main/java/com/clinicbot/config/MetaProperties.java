package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "meta")
@Getter
@Setter
public class MetaProperties {

    private final Whatsapp whatsapp = new Whatsapp();
    private final Graph graph = new Graph();

    @Getter
    @Setter
    public static class Whatsapp {
        private String apiBase = "https://graph.facebook.com/v21.0";
        private String verifyToken;
        private String accessToken;
        private String appSecret;
        private String phoneNumberId;
        /** Fallback WhatsApp Business Account id when a tenant has none saved. */
        private String wabaId;
        /** Estimated Meta per-message fees for Malaysia, in RM. Confirm in WhatsApp billing. */
        private double marketingRateRm = 0.13;
        private double utilityRateRm = 0.04;
        private double authenticationRateRm = 0.04;
        /**
         * Approved UTILITY template used for appointment reminders outside the
         * 24h customer-service window. Body variables: {{1}} = slot label
         * (or {{1}} = customer name, {{2}} = slot when the template has 2+).
         */
        private String reminderTemplateName = "appointment_reminder";
        private String reminderTemplateLanguage = "en";
    }

    @Getter
    @Setter
    public static class Graph {
        private String pageAccessToken;
        private String pageId;
        private String instagramBusinessId;
    }
}
