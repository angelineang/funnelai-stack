package com.clinicbot.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "payment")
@Getter
@Setter
public class PaymentProperties {

    private final Stripe stripe = new Stripe();

    @Getter
    @Setter
    public static class Stripe {
        private String secretKey;
        private String webhookSecret;
        private String successUrl;
        private String cancelUrl;
        /** Legacy USD price ids: kept only so grandfathered USD subscribers/history stay readable. New checkouts never use them. */
        private String priceStarter;
        private String priceGrowth;
        private String pricePro;
        /** MYR price ids (Stripe Dashboard, currency MYR). Yearly ids charge the full year: Sprout RM1,908, Grove RM4,788. Agency is custom/contact-sales, no price id. */
        private String priceSproutMonthlyMyr;
        private String priceSproutYearlyMyr;
        private String priceGroveMonthlyMyr;
        private String priceGroveYearlyMyr;
    }
}
