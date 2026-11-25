package com.clinicbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "payment")
public class PaymentProperties {

    private final Stripe stripe = new Stripe();

    public Stripe getStripe() { return stripe; }

    public static class Stripe {
        private String secretKey;
        private String webhookSecret;
        private String successUrl;
        private String cancelUrl;
        private String priceStarter;
        private String priceGrowth;
        private String pricePro;
        public String getSecretKey() { return secretKey; }
        public void setSecretKey(String secretKey) { this.secretKey = secretKey; }
        public String getWebhookSecret() { return webhookSecret; }
        public void setWebhookSecret(String webhookSecret) { this.webhookSecret = webhookSecret; }
        public String getSuccessUrl() { return successUrl; }
        public void setSuccessUrl(String successUrl) { this.successUrl = successUrl; }
        public String getCancelUrl() { return cancelUrl; }
        public void setCancelUrl(String cancelUrl) { this.cancelUrl = cancelUrl; }
        public String getPriceStarter() { return priceStarter; }
        public void setPriceStarter(String priceStarter) { this.priceStarter = priceStarter; }
        public String getPriceGrowth() { return priceGrowth; }
        public void setPriceGrowth(String priceGrowth) { this.priceGrowth = priceGrowth; }
        public String getPricePro() { return pricePro; }
        public void setPricePro(String pricePro) { this.pricePro = pricePro; }
    }
}
