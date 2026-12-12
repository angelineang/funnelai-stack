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
import org.springframework.context.annotation.Lazy;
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
    private final TelemetryService telemetryService;

    public SubscriptionBillingService(TenantRepository tenantRepository,
                                      PaymentEventRepository paymentEventRepository,
                                      PaymentProperties paymentProperties,
                                      AppProperties appProperties,
                                      LocaleService localeService,
                                      @Lazy TelemetryService telemetryService) {
        // @Lazy breaks PortalAuth → Billing → Telemetry → PortalAuth (antcore failed to start → 502).
        this.tenantRepository = tenantRepository;
        this.paymentEventRepository = paymentEventRepository;
        this.paymentProperties = paymentProperties;
        this.appProperties = appProperties;
        this.localeService = localeService;
        this.telemetryService = telemetryService;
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
            String knowledgePlan = session.getMetadata() == null ? null : session.getMetadata().get("knowledge_plan");
            if (knowledgePlan != null && knowledgePlan.trim().length() > 0) {
                return activateKnowledge(tenantCode, knowledgePlan);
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
        rememberColony(tenant, plan);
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

    @Transactional
    public boolean canUseBot(Tenant tenant) {
        if (tenant == null) {
            return false;
        }
        expireIfDue(tenant);
        return tenant.isActive() && tenant.hasActiveSubscription();
    }

    /** Starts a 30-day month when none is set, and marks the company expired once that month has passed. */
    @Transactional
    public boolean expireIfDue(Tenant tenant) {
        if (tenant == null) {
            return false;
        }
        Instant now = Instant.now();
        SubscriptionClock.Action action = SubscriptionClock.decide(tenant.getSubscriptionStatus(), tenant.getSubscriptionEndsAt(), now);
        if (action == SubscriptionClock.Action.START) {
            tenant.setSubscriptionEndsAt(now.plus(30, ChronoUnit.DAYS));
            tenantRepository.save(tenant);
            return false;
        }
        if (action == SubscriptionClock.Action.EXPIRE) {
            tenant.setSubscriptionStatus(SubscriptionStatus.EXPIRED);
            tenantRepository.save(tenant);
            saveEvent(tenant.getId(), PaymentProvider.MOCK, "subscription.expired", tenant.getCode());
            return true;
        }
        return tenant.getSubscriptionStatus() == SubscriptionStatus.EXPIRED;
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

    @Transactional
    public Map<String, Object> status(Tenant tenant) {
        expireIfDue(tenant);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("tenant", tenant.getCode());
        out.put("plan", tenant.getSubscriptionPlan().name());
        out.put("colony", tenant.getColony());
        out.put("status", tenant.getSubscriptionStatus().name());
        out.put("llmMode", tenant.getLlmMode() == null ? "PLATFORM" : tenant.getLlmMode().name());
        out.put("stripeConfigured", Boolean.valueOf(hasStripeSecret()));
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
            SubscriptionPlan plan = SubscriptionPlan.valueOf(planName);
            tenant.setSubscriptionPlan(plan);
            rememberColony(tenant, plan);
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
        rememberColony(tenant, plan);
        tenant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
        tenant.setSubscriptionEndsAt(endsAt);
        tenantRepository.save(tenant);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("tenant", tenant.getCode());
        out.put("plan", plan.name());
        out.put("colony", tenant.getColony());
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

    @Transactional
    public Map<String, Object> subscribeKnowledge(Tenant tenant, String planName) {
        String plan = planName == null ? "" : planName.trim().toUpperCase();
        if (!"PREMIUM".equals(plan) && !"VIP".equals(plan) && !"REGULAR".equals(plan)) {
            throw new IllegalArgumentException("Choose Regular, Premium, or VIP.");
        }
        if (knowledgeRank(plan) <= knowledgeRank(tenant.getKnowledgePlan())) {
            throw new IllegalArgumentException("Choose a higher tier to upgrade.");
        }
        if (appProperties.getMockPayment().isEnabled() || !hasStripeSecret()) {
            throw new IllegalStateException("Card payment is not ready. Premium is 10 USD a month and VIP is 20 USD a month.");
        }
        long cents = "VIP".equals(plan) ? 2000L : 1000L;
        String product = "VIP".equals(plan) ? "VIP knowledge base" : "Premium knowledge base";
        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            SessionCreateParams params = SessionCreateParams.builder()
                    .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                    .setSuccessUrl(paymentProperties.getStripe().getSuccessUrl())
                    .setCancelUrl(paymentProperties.getStripe().getCancelUrl())
                    .putMetadata("tenant_code", tenant.getCode())
                    .putMetadata("knowledge_plan", plan)
                    .putMetadata("plan", plan)
                    .setSubscriptionData(SessionCreateParams.SubscriptionData.builder()
                            .putMetadata("tenant_code", tenant.getCode())
                            .putMetadata("knowledge_plan", plan)
                            .build())
                    .addLineItem(SessionCreateParams.LineItem.builder()
                            .setQuantity(1L)
                            .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                                    .setCurrency("usd")
                                    .setUnitAmount(Long.valueOf(cents))
                                    .setRecurring(SessionCreateParams.LineItem.PriceData.Recurring.builder()
                                            .setInterval(SessionCreateParams.LineItem.PriceData.Recurring.Interval.MONTH)
                                            .build())
                                    .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                            .setName(product)
                                            .build())
                                    .build())
                            .build())
                    .build();
            Session session = Session.create(params);
            Map<String, Object> out = new HashMap<String, Object>();
            out.put("provider", "STRIPE");
            out.put("plan", plan);
            out.put("checkoutUrl", session.getUrl());
            out.put("sessionId", session.getId());
            saveEvent(tenant.getId(), PaymentProvider.STRIPE, "knowledge.checkout", session.getId());
            return out;
        } catch (Exception e) {
            log.error("Knowledge checkout failed ({})", e.getClass().getSimpleName());
            throw new IllegalStateException("Unable to start the knowledge payment");
        }
    }

    @Transactional
    public Map<String, Object> activateKnowledge(String tenantCode, String planName) {
        Tenant tenant = tenantRepository.findByCode(tenantCode)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
        String plan = planName == null ? "" : planName.trim().toUpperCase();
        if (!"PREMIUM".equals(plan) && !"VIP".equals(plan)) {
            throw new IllegalArgumentException("Choose Premium or VIP.");
        }
        if (knowledgeRank(plan) < knowledgeRank(tenant.getKnowledgePlan())) {
            throw new IllegalArgumentException("Choose a higher tier to upgrade.");
        }
        tenant.setKnowledgePlan(plan);
        tenantRepository.save(tenant);
        saveEvent(tenant.getId(), PaymentProvider.STRIPE, "knowledge." + plan.toLowerCase(), plan);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("tenant", tenant.getCode());
        out.put("plan", plan);
        out.put("charged", Boolean.TRUE);
        out.put("message", plan + " knowledge is active. It renews each month.");
        return out;
    }

    private static int knowledgeRank(String plan) {
        if ("VIP".equals(plan)) {
            return 2;
        }
        if ("PREMIUM".equals(plan)) {
            return 1;
        }
        return 0;
    }

    /**
     * Stripe Billing Portal for the signed-in company. Requires a configured secret and a stored customer.
     * Free has no Stripe price, so this is only the card, invoice, and cancel portal.
     */
    public Map<String, Object> createPortal(Tenant tenant) {
        if (!hasStripeSecret()) {
            throw new IllegalStateException("Stripe is not configured");
        }
        String customer = tenant.getStripeCustomerId();
        if (customer == null || customer.trim().length() == 0) {
            throw new IllegalStateException("No Stripe customer is stored for this company");
        }
        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            com.stripe.param.billingportal.SessionCreateParams params =
                    com.stripe.param.billingportal.SessionCreateParams.builder()
                            .setCustomer(customer.trim())
                            .setReturnUrl(portalReturnUrl())
                            .build();
            com.stripe.model.billingportal.Session session =
                    com.stripe.model.billingportal.Session.create(params);
            Map<String, Object> out = new HashMap<String, Object>();
            out.put("provider", "STRIPE");
            out.put("configured", Boolean.TRUE);
            out.put("portalUrl", session.getUrl());
            saveEvent(tenant.getId(), PaymentProvider.STRIPE, "billing.portal", session.getId());
            return out;
        } catch (Exception e) {
            log.error("Stripe portal failed ({})", e.getClass().getSimpleName());
            throw new IllegalStateException("Unable to open the billing portal");
        }
    }

    /** Paid checkout plans line up with the colony shown on the billing cards. Trial stays as it is. */
    private static void rememberColony(Tenant tenant, SubscriptionPlan plan) {
        if (plan == SubscriptionPlan.STARTER) {
            tenant.setColony("sprout");
        } else if (plan == SubscriptionPlan.GROWTH) {
            tenant.setColony("grove");
        } else if (plan == SubscriptionPlan.AGENCY || plan == SubscriptionPlan.PRO) {
            tenant.setColony("canopy");
        }
    }

    private String portalReturnUrl() {
        String success = paymentProperties.getStripe().getSuccessUrl();
        if (success != null) {
            int query = success.indexOf('?');
            String bare = query >= 0 ? success.substring(0, query) : success;
            int scheme = bare.indexOf("://");
            if (scheme > 0) {
                int slash = bare.indexOf('/', scheme + 3);
                if (slash > 0) {
                    return bare.substring(0, slash) + "/";
                }
                return bare + "/";
            }
        }
        String base = appProperties.getPublicBaseUrl();
        if (base == null || base.trim().length() == 0) {
            return "http://localhost:8080/";
        }
        return base.endsWith("/") ? base : base + "/";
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
        String code = null;
        if (tenantId != null) {
            Tenant tenant = tenantRepository.findById(tenantId).orElse(null);
            if (tenant != null) {
                code = tenant.getCode();
            }
        }
        telemetryService.recordEvent(TelemetryService.MODULE_PAYMENT, "payment." + type,
                provider == null ? "payment" : provider.name().toLowerCase(),
                "{\"externalId\":\"" + (externalId == null ? "" : externalId.replace("\"", "'")) + "\"}",
                tenantId, code, 200);
    }
}
