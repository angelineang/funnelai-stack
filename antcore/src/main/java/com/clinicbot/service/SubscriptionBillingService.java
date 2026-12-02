package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.PaymentProperties;
import com.clinicbot.domain.*;
import com.clinicbot.repository.PaymentEventRepository;
import com.clinicbot.repository.TenantRepository;
import com.stripe.Stripe;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;

@Service
public class SubscriptionBillingService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionBillingService.class);

    private final TenantRepository tenantRepository;
    private final PaymentEventRepository paymentEventRepository;
    private final PaymentProperties paymentProperties;
    private final AppProperties appProperties;
    private final LocaleService localeService;

    public SubscriptionBillingService(TenantRepository tenantRepository,
                                      PaymentEventRepository paymentEventRepository,
                                      PaymentProperties paymentProperties,
                                      AppProperties appProperties,
                                      LocaleService localeService) {
        this.tenantRepository = tenantRepository;
        this.paymentEventRepository = paymentEventRepository;
        this.paymentProperties = paymentProperties;
        this.appProperties = appProperties;
        this.localeService = localeService;
    }

    @Transactional
    public Map<String, Object> createCheckout(String tenantCode, SubscriptionPlan plan) {
        Tenant tenant = tenantRepository.findByCode(tenantCode)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));

        if (appProperties.getMockPayment().isEnabled() || !hasStripeSecret()) {
            return activateWithoutCharge(tenant, plan);
        }

        Map<String, Object> out = new HashMap<String, Object>();
        out.put("tenant", tenant.getCode());
        out.put("plan", plan.name());

        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            String priceId = priceForPlan(plan);
            SessionCreateParams.Builder params = SessionCreateParams.builder()
                    .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                    .setSuccessUrl(paymentProperties.getStripe().getSuccessUrl())
                    .setCancelUrl(paymentProperties.getStripe().getCancelUrl())
                    .putMetadata("tenant_code", tenant.getCode())
                    .putMetadata("plan", plan.name())
                    .addLineItem(SessionCreateParams.LineItem.builder()
                            .setPrice(priceId)
                            .setQuantity(1L)
                            .build());
            String email = tenant.getBillingEmail();
            if (email != null && email.contains("@") && !email.endsWith(".local")) {
                params.setCustomerEmail(email);
            }
            Session session = Session.create(params.build());
            out.put("provider", "STRIPE");
            out.put("checkoutUrl", session.getUrl());
            out.put("sessionId", session.getId());
            saveEvent(tenant.getId(), PaymentProvider.STRIPE, "checkout.session.created", session.getId());
            return out;
        } catch (Exception e) {
            log.error("Stripe checkout failed ({})", e.getClass().getSimpleName());
            throw new IllegalStateException("Unable to create checkout");
        }
    }

    @Transactional
    public Map<String, Object> confirmCheckout(String sessionId) {
        if (sessionId == null || sessionId.trim().length() == 0) {
            throw new IllegalArgumentException("Checkout session is missing");
        }
        if (!hasStripeSecret()) {
            throw new IllegalStateException("Stripe test key is not configured");
        }
        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            Session session = Session.retrieve(sessionId.trim());
            String tenantCode = session.getMetadata() == null ? null : session.getMetadata().get("tenant_code");
            String planName = session.getMetadata() == null ? null : session.getMetadata().get("plan");
            if (tenantCode == null || planName == null) {
                throw new IllegalArgumentException("Checkout session is missing the company");
            }
            if (!"complete".equals(session.getStatus())) {
                throw new IllegalStateException("Checkout is not complete");
            }
            markActiveFromWebhook(tenantCode, session.getCustomer(), session.getSubscription(), SubscriptionPlan.valueOf(planName));
            Tenant tenant = tenantRepository.findByCode(tenantCode)
                    .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
            Map<String, Object> out = status(tenant);
            out.put("provider", "STRIPE");
            out.put("charged", Boolean.TRUE);
            out.put("message", planName + " is active. The test card was accepted.");
            return out;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.error("Stripe confirm failed ({})", e.getClass().getSimpleName());
            throw new IllegalStateException("Unable to confirm checkout");
        }
    }

    @Transactional
    public void markActiveFromWebhook(String tenantCode, String stripeCustomerId, String subscriptionId, SubscriptionPlan plan) {
        Tenant tenant = tenantRepository.findByCode(tenantCode)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
        tenant.setSubscriptionPlan(plan);
        tenant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
        tenant.setStripeCustomerId(stripeCustomerId);
        tenant.setStripeSubscriptionId(subscriptionId);
        tenant.setSubscriptionEndsAt(Instant.now().plus(30, ChronoUnit.DAYS));
        tenantRepository.save(tenant);
        saveEvent(tenant.getId(), PaymentProvider.STRIPE, "subscription.active", subscriptionId);
    }

    @Transactional
    public void markPastDue(String stripeCustomerId) {
        tenantRepository.findByStripeCustomerId(stripeCustomerId).ifPresent(tenant -> {
            tenant.setSubscriptionStatus(SubscriptionStatus.PAST_DUE);
            tenantRepository.save(tenant);
            saveEvent(tenant.getId(), PaymentProvider.STRIPE, "invoice.payment_failed", stripeCustomerId);
        });
    }

    public boolean canUseBot(Tenant tenant) {
        return tenant.isActive() && tenant.hasActiveSubscription();
    }

    /**
     * Starter, Growth, Agency, and Pro are the existing paid plans.
     * An active company on one of those plans, with an active or trialing subscription, may store
     * more than the included knowledge allowance. Trial, past due, canceled, expired, and inactive
     * companies stay on the included allowance. No separate knowledge price is used.
     */
    public boolean allowsExtraKnowledge(Tenant tenant) {
        return extraKnowledge(tenant);
    }

    static boolean extraKnowledge(Tenant tenant) {
        if (tenant == null || !tenant.isActive() || !tenant.hasActiveSubscription()) {
            return false;
        }
        SubscriptionPlan plan = tenant.getSubscriptionPlan();
        return plan == SubscriptionPlan.STARTER
                || plan == SubscriptionPlan.GROWTH
                || plan == SubscriptionPlan.AGENCY
                || plan == SubscriptionPlan.PRO;
    }

    public int channelLimit(SubscriptionPlan plan) {
        if (plan == SubscriptionPlan.GROWTH) {
            return 3;
        }
        if (plan == SubscriptionPlan.AGENCY || plan == SubscriptionPlan.PRO) {
            return 10;
        }
        return 1;
    }

    public Map<String, Object> status(Tenant tenant) {
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("tenant", tenant.getCode());
        out.put("plan", tenant.getSubscriptionPlan().name());
        out.put("status", tenant.getSubscriptionStatus().name());
        out.put("channelLimit", channelLimit(tenant.getSubscriptionPlan()));
        out.put("botAllowed", canUseBot(tenant));
        out.put("endsAt", tenant.getSubscriptionEndsAt());
        return out;
    }

    @Transactional
    public Map<String, Object> applyStatus(String tenantCode, String statusName, String planName) {
        Tenant tenant = tenantRepository.findByCode(tenantCode)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
        if (planName != null && planName.length() > 0) {
            tenant.setSubscriptionPlan(SubscriptionPlan.valueOf(planName));
        }
        SubscriptionStatus status = SubscriptionStatus.valueOf(statusName);
        tenant.setSubscriptionStatus(status);
        if (status == SubscriptionStatus.ACTIVE || status == SubscriptionStatus.TRIALING) {
            tenant.setSubscriptionEndsAt(Instant.now().plus(30, ChronoUnit.DAYS));
        }
        tenantRepository.save(tenant);
        saveEvent(tenant.getId(), PaymentProvider.MOCK, "billing.webhook", status.name());
        return status(tenant);
    }

    private Map<String, Object> activateWithoutCharge(Tenant tenant, SubscriptionPlan plan) {
        Instant endsAt = Instant.now().plus(30, ChronoUnit.DAYS);
        tenant.setSubscriptionPlan(plan);
        tenant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
        tenant.setSubscriptionEndsAt(endsAt);
        tenantRepository.save(tenant);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("tenant", tenant.getCode());
        out.put("plan", plan.name());
        out.put("status", SubscriptionStatus.ACTIVE.name());
        out.put("endsAt", endsAt.toString());
        out.put("activeUntil", endsAt.toString());
        out.put("charged", Boolean.FALSE);
        out.put("provider", "MOCK");
        out.put("message", localeService.msg("billing.active", tenant.getLocale())
                + " " + plan.name() + " is active for 30 days, until " + endsAt.toString() + ". No card was charged.");
        saveEvent(tenant.getId(), PaymentProvider.MOCK, "mock_checkout", plan.name());
        return out;
    }

    private boolean hasStripeSecret() {
        String key = paymentProperties.getStripe().getSecretKey();
        if (key == null) {
            return false;
        }
        String trimmed = key.trim();
        if (trimmed.length() == 0 || "changeme".equalsIgnoreCase(trimmed) || "sk_test_changeme".equals(trimmed)) {
            return false;
        }
        return trimmed.startsWith("sk_");
    }

    private String priceForPlan(SubscriptionPlan plan) {
        if (plan == SubscriptionPlan.GROWTH) {
            return paymentProperties.getStripe().getPriceGrowth();
        }
        if (plan == SubscriptionPlan.PRO || plan == SubscriptionPlan.AGENCY) {
            return paymentProperties.getStripe().getPricePro();
        }
        return paymentProperties.getStripe().getPriceStarter();
    }

    private void saveEvent(Long tenantId, PaymentProvider provider, String type, String externalId) {
        PaymentEvent e = new PaymentEvent();
        e.setTenantId(tenantId);
        e.setProvider(provider);
        e.setEventType(type);
        e.setExternalEventId(externalId);
        e.setPayloadJson(externalId);
        paymentEventRepository.save(e);
    }
}
