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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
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
    private final StripePriceSyncService stripePriceSyncService;

    @Autowired
    public SubscriptionBillingService(TenantRepository tenantRepository,
                                      PaymentEventRepository paymentEventRepository,
                                      PaymentProperties paymentProperties,
                                      AppProperties appProperties,
                                      LocaleService localeService,
                                      @Lazy TelemetryService telemetryService,
                                      StripePriceSyncService stripePriceSyncService) {
        // @Lazy breaks PortalAuth → Billing → Telemetry → PortalAuth (antcore failed to start → 502).
        this.tenantRepository = tenantRepository;
        this.paymentEventRepository = paymentEventRepository;
        this.paymentProperties = paymentProperties;
        this.appProperties = appProperties;
        this.localeService = localeService;
        this.telemetryService = telemetryService;
        this.stripePriceSyncService = stripePriceSyncService;
    }

    /** Test/legacy constructor without price sync (env price ids only). */
    public SubscriptionBillingService(TenantRepository tenantRepository,
                                      PaymentEventRepository paymentEventRepository,
                                      PaymentProperties paymentProperties,
                                      AppProperties appProperties,
                                      LocaleService localeService,
                                      TelemetryService telemetryService) {
        this(tenantRepository, paymentEventRepository, paymentProperties, appProperties,
                localeService, telemetryService, null);
    }

    @Transactional
    public Map<String, Object> createCheckout(String tenantCode, SubscriptionPlan plan) {
        return createCheckout(tenantCode, plan, "month");
    }

    @Transactional
    public Map<String, Object> createCheckout(String tenantCode, SubscriptionPlan plan, String intervalRaw) {
        Tenant tenant = tenantRepository.findByCode(tenantCode)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
        String interval = normalizeInterval(intervalRaw);
        if (plan == SubscriptionPlan.AGENCY || plan == SubscriptionPlan.PRO) {
            throw new IllegalArgumentException("Agency is custom pricing. Contact sales at admin@antcore.ai and we will set it up with you. No charge was made.");
        }
        if (appProperties.getMockPayment().isEnabled()) {
            return activateWithoutCharge(tenant, plan, interval, null);
        }
        if (!hasStripeSecret()) {
            throw new IllegalStateException("Stripe secret key is not configured on the server. "
                    + "Set STRIPE_SECRET_KEY in the server .env and restart, then Sync Stripe prices on the Billing page. "
                    + "No charge was made.");
        }
        String priceId = myrPriceId(plan, interval);
        if (!isConfiguredPriceId(priceId) && stripePriceSyncService != null) {
            // Auto-create/find the MYR prices in Stripe, persist ids, then check out for real.
            Map<String, Object> sync = stripePriceSyncService.sync();
            priceId = myrPriceId(plan, interval);
            if (!isConfiguredPriceId(priceId)) {
                throw new IllegalStateException(String.valueOf(sync.get("error") != null
                        ? sync.get("error")
                        : "Stripe MYR prices could not be set up. Use Sync Stripe prices on the Billing page. No charge was made."));
            }
        }
        if (!isConfiguredPriceId(priceId)) {
            throw new IllegalStateException("Stripe MYR prices are not set up yet. "
                    + "Use Sync Stripe prices on the Billing page. No charge was made.");
        }

        Map<String, Object> out = new HashMap<String, Object>();
        out.put("tenant", tenant.getCode());
        out.put("plan", plan.name());
        out.put("currency", "MYR");
        out.put("interval", interval);
        out.put("amountRm", Long.valueOf(priceRmCharge(colonyForPlan(plan), interval)));

        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            SessionCreateParams.Builder params = SessionCreateParams.builder()
                    .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                    .setSuccessUrl(paymentProperties.getStripe().getSuccessUrl())
                    .setCancelUrl(paymentProperties.getStripe().getCancelUrl())
                    .putMetadata("tenant_code", tenant.getCode())
                    .putMetadata("plan", plan.name())
                    .putMetadata("currency", "MYR")
                    .putMetadata("interval", interval)
                    .putMetadata("colony", colonyForPlan(plan))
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
            String interval = session.getMetadata() == null ? null : session.getMetadata().get("interval");
            String currency = session.getMetadata() == null ? null : session.getMetadata().get("currency");
            markActiveFromWebhook(tenantCode, session.getCustomer(), session.getSubscription(),
                    SubscriptionPlan.valueOf(planName), interval, currency);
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
        markActiveFromWebhook(tenantCode, stripeCustomerId, subscriptionId, plan, null, null);
    }

    @Transactional
    public void markActiveFromWebhook(String tenantCode, String stripeCustomerId, String subscriptionId,
                                      SubscriptionPlan plan, String intervalRaw, String currencyRaw) {
        Tenant tenant = tenantRepository.findByCode(tenantCode)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
        String interval = normalizeInterval(intervalRaw);
        // Sessions created before RM pricing carry no currency: they are legacy USD.
        String currency = currencyRaw != null && currencyRaw.trim().length() > 0
                ? currencyRaw.trim().toUpperCase() : "USD";
        tenant.setSubscriptionPlan(plan);
        rememberColony(tenant, plan);
        tenant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
        tenant.setStripeCustomerId(stripeCustomerId);
        tenant.setStripeSubscriptionId(subscriptionId);
        tenant.setBillingCurrency(currency);
        tenant.setBillingInterval(interval);
        clearPending(tenant, false);
        tenant.setSubscriptionEndsAt(Instant.now().plus("year".equals(interval) ? 365 : 30, ChronoUnit.DAYS));
        tenantRepository.save(tenant);
        saveEvent(tenant.getId(), PaymentProvider.STRIPE, "subscription.active", subscriptionId);
        long amount = "MYR".equals(currency)
                ? priceRmCharge(tenant.getColony(), interval) : priceUsdForColony(tenant.getColony());
        recordHistory(tenant, "payment.renewed", tenant.getColony(), amount, currency, interval,
                "ACTIVE", plan.name() + " subscription active via Stripe");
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
        applyPendingIfDue(tenant);
        Instant now = Instant.now();
        if (tenant.isSubscriptionCancelAtPeriodEnd() && tenant.getSubscriptionEndsAt() != null
                && !tenant.getSubscriptionEndsAt().isAfter(now)) {
            tenant.setSubscriptionCancelAtPeriodEnd(false);
            tenant.setSubscriptionStatus(SubscriptionStatus.CANCELED);
            tenant.setSubscriptionCancelledAt(now);
            tenantRepository.save(tenant);
            recordHistory(tenant, "subscription.cancelled", tenant.getColony(), 0L, currencyOf(tenant), intervalOf(tenant), "CANCELED",
                    "Subscription ended at period end; access stopped");
            return true;
        }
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

    /** Aligned with the billing/landing cards: Free 1, Sprout 3, Grove 10, Agency 50 channels. */
    public int channelLimit(SubscriptionPlan plan) {
        if (plan == SubscriptionPlan.GROWTH) {
            return 10;
        }
        if (plan == SubscriptionPlan.AGENCY || plan == SubscriptionPlan.PRO) {
            return 50;
        }
        if (plan == SubscriptionPlan.STARTER) {
            return 3;
        }
        return 1;
    }

    /** Canonical plan limits shown on billing + landing (chatbots / knowledge items / channels / tokens per month). */
    static Map<String, Object> planLimits(String colony) {
        Map<String, Object> limits = new HashMap<String, Object>();
        if ("canopy".equals(colony)) {
            limits.put("chatbots", 999); limits.put("knowledgeItems", 50000);
            limits.put("channels", 50); limits.put("tokensPerMonth", 50000000);
        } else if ("grove".equals(colony)) {
            limits.put("chatbots", 5); limits.put("knowledgeItems", 2000);
            limits.put("channels", 10); limits.put("tokensPerMonth", 5000000);
        } else if ("sprout".equals(colony)) {
            limits.put("chatbots", 1); limits.put("knowledgeItems", 200);
            limits.put("channels", 3); limits.put("tokensPerMonth", 500000);
        } else {
            limits.put("chatbots", 1); limits.put("knowledgeItems", 20);
            limits.put("channels", 1); limits.put("tokensPerMonth", 50000);
        }
        return limits;
    }

    @Transactional
    public Map<String, Object> status(Tenant tenant) {
        applyPendingIfDue(tenant);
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
        out.put("cancelAtPeriodEnd", Boolean.valueOf(tenant.isSubscriptionCancelAtPeriodEnd()));
        out.put("cancelledAt", tenant.getSubscriptionCancelledAt());
        out.put("pendingColony", tenant.getPendingColony());
        out.put("pendingEffectiveAt", tenant.getPendingPlanEffectiveAt());
        out.put("pendingInterval", tenant.getPendingInterval());
        out.put("pendingCheckoutDue", Boolean.valueOf(pendingCheckoutDue(tenant)));
        out.put("currency", currencyOf(tenant));
        out.put("interval", intervalOf(tenant));
        out.put("grandfatheredUsd", Boolean.valueOf(isGrandfatheredUsd(tenant)));
        out.put("legacyUsdMonthly", Long.valueOf(isGrandfatheredUsd(tenant) ? priceUsdForColony(tenant.getColony()) : 0L));
        out.put("stripeMyrConfigured", Boolean.valueOf(stripeMyrConfigured()));
        out.put("stripePriceSource", stripePriceSyncService == null ? "env" : stripePriceSyncService.priceSource());
        out.put("stripeSyncError", stripePriceSyncService == null ? null : stripePriceSyncService.lastError());
        out.put("canSyncStripePrices", Boolean.FALSE);
        out.put("mockPayment", Boolean.valueOf(appProperties.getMockPayment().isEnabled()));
        out.put("pricing", pricingCatalog());
        out.put("limits", planLimits(tenant.getColony()));
        return out;
    }

    static int colonyRank(String colony) {
        if ("canopy".equals(colony)) return 3;
        if ("grove".equals(colony)) return 2;
        if ("sprout".equals(colony)) return 1;
        return 0;
    }

    static String normalizeColony(String value) {
        String code = value == null ? "" : value.trim().toLowerCase();
        if ("free".equals(code) || "sprout".equals(code) || "grove".equals(code) || "canopy".equals(code)) {
            return code;
        }
        throw new IllegalArgumentException("Choose Free, Sprout, Grove, or Canopy.");
    }

    static SubscriptionPlan planForColony(String colony) {
        if ("grove".equals(colony)) return SubscriptionPlan.GROWTH;
        if ("canopy".equals(colony)) return SubscriptionPlan.AGENCY;
        if ("sprout".equals(colony)) return SubscriptionPlan.STARTER;
        return SubscriptionPlan.TRIAL;
    }

    /** Legacy USD monthly prices, grandfathered subscribers + old history only. */
    static long priceUsdForColony(String colony) {
        if ("canopy".equals(colony)) return 999L;
        if ("grove".equals(colony)) return 199L;
        if ("sprout".equals(colony)) return 49L;
        return 0L;
    }

    /** RM per month on monthly billing. Agency (canopy) is custom: -1. */
    static long priceRmMonthly(String colony) {
        if ("grove".equals(colony)) return 499L;
        if ("sprout".equals(colony)) return 199L;
        if ("canopy".equals(colony)) return -1L;
        return 0L;
    }

    /** RM per month equivalent on yearly billing (~20% off): Sprout 159, Grove 399. */
    static long priceRmYearlyMonthly(String colony) {
        if ("grove".equals(colony)) return 399L;
        if ("sprout".equals(colony)) return 159L;
        if ("canopy".equals(colony)) return -1L;
        return 0L;
    }

    /** Amount actually charged per cycle in RM (yearly = monthly-equivalent x 12). */
    static long priceRmCharge(String colony, String interval) {
        if ("canopy".equals(colony)) return -1L;
        if ("year".equals(normalizeInterval(interval))) {
            return priceRmYearlyMonthly(colony) * 12L;
        }
        return priceRmMonthly(colony);
    }

    static String normalizeInterval(String value) {
        String code = value == null ? "" : value.trim().toLowerCase();
        if ("year".equals(code) || "yearly".equals(code) || "annual".equals(code)) return "year";
        return "month";
    }

    static String colonyForPlan(SubscriptionPlan plan) {
        if (plan == SubscriptionPlan.GROWTH) return "grove";
        if (plan == SubscriptionPlan.AGENCY || plan == SubscriptionPlan.PRO) return "canopy";
        if (plan == SubscriptionPlan.STARTER) return "sprout";
        return "free";
    }

    static String intervalOf(Tenant tenant) {
        return normalizeInterval(tenant.getBillingInterval());
    }

    /** Existing paid Stripe subscribers from before RM pricing keep their USD price until they choose to switch. */
    static boolean isGrandfatheredUsd(Tenant tenant) {
        if (tenant == null || "free".equals(tenant.getColony())) return false;
        String currency = tenant.getBillingCurrency();
        if (currency != null && currency.trim().length() > 0) {
            return "USD".equalsIgnoreCase(currency.trim());
        }
        return tenant.getStripeSubscriptionId() != null
                && tenant.getStripeSubscriptionId().trim().length() > 0;
    }

    static String currencyOf(Tenant tenant) {
        return isGrandfatheredUsd(tenant) ? "USD" : "MYR";
    }

    private boolean stripeMyrConfigured() {
        if (stripePriceSyncService != null) {
            return stripePriceSyncService.isFullyConfigured();
        }
        return isConfiguredPriceId(paymentProperties.getStripe().getPriceSproutMonthlyMyr())
                && isConfiguredPriceId(paymentProperties.getStripe().getPriceSproutYearlyMyr())
                && isConfiguredPriceId(paymentProperties.getStripe().getPriceGroveMonthlyMyr())
                && isConfiguredPriceId(paymentProperties.getStripe().getPriceGroveYearlyMyr());
    }

    static boolean isConfiguredPriceId(String priceId) {
        if (priceId == null) return false;
        String trimmed = priceId.trim();
        return trimmed.startsWith("price_") && trimmed.length() > 10
                && !"price_starter".equals(trimmed) && !"price_growth".equals(trimmed)
                && !"price_pro".equals(trimmed);
    }

    private List<Map<String, Object>> pricingCatalog() {
        List<Map<String, Object>> catalog = new ArrayList<Map<String, Object>>();
        String[] colonies = new String[] {"free", "sprout", "grove", "canopy"};
        for (String colony : colonies) {
            Map<String, Object> row = new HashMap<String, Object>();
            row.put("colony", colony);
            row.put("currency", "MYR");
            row.put("custom", Boolean.valueOf("canopy".equals(colony)));
            row.put("monthlyRm", Long.valueOf(priceRmMonthly(colony)));
            row.put("yearlyMonthlyRm", Long.valueOf(priceRmYearlyMonthly(colony)));
            row.put("yearlyTotalRm", Long.valueOf("canopy".equals(colony) ? -1L : priceRmCharge(colony, "year")));
            row.put("limits", planLimits(colony));
            catalog.add(row);
        }
        return catalog;
    }

    /** Pending switch that still needs an explicit RM checkout (never auto-charged/applied free). */
    boolean pendingCheckoutDue(Tenant tenant) {
        if (tenant == null || tenant.getPendingColony() == null
                || tenant.getPendingPlanEffectiveAt() == null) {
            return false;
        }
        return pendingRequiresCheckout(tenant)
                && !tenant.getPendingPlanEffectiveAt().isAfter(Instant.now());
    }

    private boolean pendingRequiresCheckout(Tenant tenant) {
        String target = tenant.getPendingColony();
        if (target == null || "free".equals(target) || "canopy".equals(target)) return false;
        return isGrandfatheredUsd(tenant)
                || colonyRank(target) >= colonyRank(tenant.getColony());
    }

    /**
     * Switch plan from the Billing pop-out, in RM (monthly or yearly).
     * Agency is custom/contact-sales and is never checked out here.
     * Grandfathered USD subscribers are never charged by surprise: while their paid
     * cycle is running, any switch to an RM plan is recorded as pending for cycle
     * end, and they complete the RM checkout explicitly then (or earlier, by choice).
     * Downgrades and interval changes also wait for cycle end. Other upgrades
     * check out immediately at the RM price for the chosen interval.
     */
    @Transactional
    public Map<String, Object> switchPlan(Tenant tenant, String targetColonyRaw) {
        return switchPlan(tenant, targetColonyRaw, intervalOf(tenant));
    }

    @Transactional
    public Map<String, Object> switchPlan(Tenant tenant, String targetColonyRaw, String intervalRaw) {
        applyPendingIfDue(tenant);
        String target = normalizeColony(targetColonyRaw);
        String interval = "free".equals(target) ? "month" : normalizeInterval(intervalRaw);
        String current = tenant.getColony();
        if ("canopy".equals(target)) {
            // Existing Agency (canopy) tenants keep their plan; any move onto/renewing Agency is arranged with sales, never auto-charged.
            throw new IllegalArgumentException("Agency is custom pricing. Contact sales at admin@antcore.ai and we will set it up with you. No charge was made.");
        }
        boolean samePlan = target.equals(current);
        boolean sameInterval = interval.equals(intervalOf(tenant));
        boolean grandfathered = isGrandfatheredUsd(tenant);
        // Completing a pending RM checkout the user explicitly confirmed.
        boolean completingPending = target.equals(tenant.getPendingColony())
                && interval.equals(normalizeInterval(tenant.getPendingInterval()));
        if (samePlan && (sameInterval || "free".equals(target)) && !grandfathered && !completingPending) {
            throw new IllegalArgumentException("You are already on the " + target + " plan.");
        }
        Instant now = Instant.now();
        Instant endsAt = tenant.getSubscriptionEndsAt();
        boolean cycleRunning = tenant.hasActiveSubscription() && endsAt != null && endsAt.isAfter(now)
                && colonyRank(current) > 0;
        boolean downgrade = colonyRank(target) < colonyRank(current);
        boolean intervalChange = samePlan && !sameInterval;
        // No surprise charge: grandfathered migration, downgrade, and interval
        // changes wait until the current paid cycle ends.
        if (cycleRunning && !completingPending && (grandfathered || downgrade || intervalChange)) {
            tenant.setPendingColony(target);
            tenant.setPendingInterval(interval);
            tenant.setPendingPlanEffectiveAt(endsAt);
            String stripeNote = downgrade ? scheduleStripeDowngrade(tenant, target, endsAt) : "";
            tenantRepository.save(tenant);
            recordHistory(tenant, downgrade ? "plan.downgrade_scheduled" : "plan.switch_scheduled",
                    target, priceRmCharge(target, interval), "MYR", interval, "PENDING",
                    "Switch from " + current + " to " + target + " (" + interval + ") scheduled for " + endsAt + stripeNote);
            Map<String, Object> out = status(tenant);
            out.put("changeType", downgrade ? "downgrade" : "pending-switch");
            out.put("message", grandfathered && !downgrade
                    ? "No charge now. You keep your current USD price until " + endsAt
                            + ". From then, " + target + " is RM" + priceRmCharge(target, interval)
                            + " per " + interval + " — complete the RM checkout at cycle end to continue. You can cancel this pending switch anytime before that."
                    : "You still have an ongoing " + current + " subscription until " + endsAt
                            + ". The switch to " + target + " (" + interval + ") takes effect from the next cycle. No charge now.");
            return out;
        }
        if (downgrade && !cycleRunning) {
            applyColony(tenant, target, interval, now);
            recordHistory(tenant, "plan.downgrade_applied", target, priceRmCharge(target, interval), "MYR", interval, "ACTIVE",
                    "Downgraded from " + current + " to " + target + " immediately (no paid cycle running)");
            Map<String, Object> out = status(tenant);
            out.put("changeType", "downgrade");
            out.put("message", "Downgraded to " + target + " now.");
            return out;
        }
        // Upgrade, new paid plan, grandfathered switch after cycle end, or explicit
        // completion of a pending switch: RM checkout (or labelled mock) now.
        clearPending(tenant, false);
        Map<String, Object> out = createCheckout(tenant.getCode(), planForColony(target), interval);
        out.put("changeType", "upgrade");
        if (out.get("checkoutUrl") != null) {
            out.put("message", "Complete checkout to start " + target + " at RM"
                    + priceRmCharge(target, interval) + " per " + interval + ".");
        }
        recordHistory(tenant, "plan.upgraded", target, priceRmCharge(target, interval), "MYR", interval, "ACTIVE",
                "Switched from " + current + " to " + target + " (" + interval + ")");
        return out;
    }

    @Transactional
    public Map<String, Object> cancelPendingDowngrade(Tenant tenant) {
        String pending = tenant.getPendingColony();
        if (pending == null) {
            throw new IllegalArgumentException("There is no pending downgrade to cancel.");
        }
        releaseStripeDowngrade(tenant);
        clearPending(tenant, true);
        recordHistory(tenant, "plan.downgrade_cancelled", tenant.getColony(),
                currentAmount(tenant), currencyOf(tenant), intervalOf(tenant), "ACTIVE",
                "Pending downgrade to " + pending + " cancelled; staying on " + tenant.getColony());
        Map<String, Object> out = status(tenant);
        out.put("message", "Pending downgrade cancelled. You stay on " + tenant.getColony() + ".");
        return out;
    }

    private void clearPending(Tenant tenant, boolean save) {
        tenant.setPendingColony(null);
        tenant.setPendingInterval(null);
        tenant.setPendingPlanEffectiveAt(null);
        tenant.setStripeScheduleId(null);
        if (save) {
            tenantRepository.save(tenant);
        }
    }

    /** Applies a due pending downgrade. Called from status/canUseBot paths so no cron is needed. */
    @Transactional
    public boolean applyPendingIfDue(Tenant tenant) {
        if (tenant == null || tenant.getPendingColony() == null
                || tenant.getPendingPlanEffectiveAt() == null) {
            return false;
        }
        Instant effective = tenant.getPendingPlanEffectiveAt();
        if (effective.isAfter(Instant.now())) {
            return false;
        }
        if (pendingRequiresCheckout(tenant)) {
            // Due, but the RM checkout must be completed explicitly: keep the
            // pending record so the portal can prompt. Never charge or grant free.
            return false;
        }
        String target = tenant.getPendingColony();
        String interval = normalizeInterval(tenant.getPendingInterval());
        String from = tenant.getColony();
        clearPending(tenant, false);
        applyColony(tenant, target, interval, effective);
        recordHistory(tenant, "plan.downgrade_applied", target, priceRmCharge(target, interval), "MYR", interval, "ACTIVE",
                "Downgrade from " + from + " to " + target + " applied at cycle end");
        return true;
    }

    private void applyColony(Tenant tenant, String colony, Instant cycleStart) {
        applyColony(tenant, colony, "month", cycleStart);
    }

    private void applyColony(Tenant tenant, String colony, String intervalRaw, Instant cycleStart) {
        String interval = "free".equals(colony) ? "month" : normalizeInterval(intervalRaw);
        tenant.setColony(colony);
        tenant.setSubscriptionPlan(planForColony(colony));
        tenant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
        tenant.setBillingCurrency("MYR");
        tenant.setBillingInterval(interval);
        tenant.setSubscriptionEndsAt(cycleStart.plus("year".equals(interval) ? 365 : 30, ChronoUnit.DAYS));
        if ("free".equals(colony)) {
            tenant.setStripeSubscriptionId(null);
        }
        tenantRepository.save(tenant);
    }

    /** Amount of the tenant's current cycle in their current currency (USD if grandfathered, else RM). */
    private long currentAmount(Tenant tenant) {
        return isGrandfatheredUsd(tenant)
                ? priceUsdForColony(tenant.getColony())
                : Math.max(0L, priceRmCharge(tenant.getColony(), intervalOf(tenant)));
    }

    /** Best-effort Stripe side of a downgrade; stored pending record remains authoritative. */
    private String scheduleStripeDowngrade(Tenant tenant, String target, Instant endsAt) {
        if (!hasStripeSecret() || tenant.getStripeSubscriptionId() == null
                || tenant.getStripeSubscriptionId().trim().length() == 0) {
            return " (stored pending change; no Stripe subscription to schedule)";
        }
        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            if ("free".equals(target)) {
                com.stripe.model.Subscription sub =
                        com.stripe.model.Subscription.retrieve(tenant.getStripeSubscriptionId().trim());
                sub.update(com.stripe.param.SubscriptionUpdateParams.builder()
                        .setCancelAtPeriodEnd(Boolean.TRUE).build());
                return " (Stripe cancel-at-period-end set)";
            }
            com.stripe.model.SubscriptionSchedule schedule = com.stripe.model.SubscriptionSchedule.create(
                    com.stripe.param.SubscriptionScheduleCreateParams.builder()
                            .setFromSubscription(tenant.getStripeSubscriptionId().trim())
                            .build());
            tenant.setStripeScheduleId(schedule.getId());
            return " (Stripe subscription schedule " + schedule.getId() + " created; phases follow the stored pending change)";
        } catch (Exception e) {
            log.warn("Stripe downgrade scheduling failed ({}); stored pending change applies at cycle end",
                    e.getClass().getSimpleName());
            return " (Stripe scheduling failed; stored pending change applies at cycle end)";
        }
    }

    private void releaseStripeDowngrade(Tenant tenant) {
        if (!hasStripeSecret()) {
            return;
        }
        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            if (tenant.getStripeScheduleId() != null && tenant.getStripeScheduleId().trim().length() > 0) {
                com.stripe.model.SubscriptionSchedule.retrieve(tenant.getStripeScheduleId().trim()).release();
            } else if (tenant.getStripeSubscriptionId() != null
                    && tenant.getStripeSubscriptionId().trim().length() > 0) {
                com.stripe.model.Subscription sub =
                        com.stripe.model.Subscription.retrieve(tenant.getStripeSubscriptionId().trim());
                sub.update(com.stripe.param.SubscriptionUpdateParams.builder()
                        .setCancelAtPeriodEnd(Boolean.FALSE).build());
            }
        } catch (Exception e) {
            log.warn("Stripe downgrade release failed ({})", e.getClass().getSimpleName());
        }
    }

    /** Subscription history row, stored in payment_event with a small JSON payload. */
    void recordHistory(Tenant tenant, String type, String colony, long amountUsd, String status, String message) {
        recordHistory(tenant, type, colony, amountUsd, "USD", "month", status, message);
    }

    void recordHistory(Tenant tenant, String type, String colony, long amount, String currency,
                       String interval, String status, String message) {
        String cur = currency == null ? "MYR" : currency.trim().toUpperCase();
        String payload = "{\"colony\":\"" + colony + "\",\"amount\":" + amount
                + ",\"currency\":\"" + cur + "\",\"interval\":\"" + normalizeInterval(interval) + "\""
                + ("USD".equals(cur) ? ",\"amountUsd\":" + amount : ",\"amountRm\":" + amount)
                + ",\"status\":\"" + status + "\",\"message\":\""
                + String.valueOf(message).replace("\\", " ").replace("\"", "'") + "\"}";
        PaymentEvent e = new PaymentEvent();
        e.setTenantId(tenant.getId());
        e.setProvider(hasStripeSecret() ? PaymentProvider.STRIPE : PaymentProvider.MOCK);
        e.setEventType(type);
        e.setExternalEventId(colony);
        e.setPayloadJson(payload);
        paymentEventRepository.save(e);
    }

    /**
     * Stop subscription. Default: cancel at period end (access until endsAt, resumable).
     * Immediate: access stops now. Stripe subscription is cancelled/scheduled when integrated;
     * the stored flags drive the portal either way.
     */
    @Transactional
    public Map<String, Object> cancelSubscription(Tenant tenant, boolean immediate) {
        if (tenant.getSubscriptionStatus() == SubscriptionStatus.CANCELED) {
            throw new IllegalArgumentException("Subscription is already cancelled.");
        }
        Instant now = Instant.now();
        clearPending(tenant, false);
        if (immediate) {
            stripeCancel(tenant, true);
            tenant.setSubscriptionCancelAtPeriodEnd(false);
            tenant.setSubscriptionStatus(SubscriptionStatus.CANCELED);
            tenant.setSubscriptionCancelledAt(now);
            tenant.setSubscriptionEndsAt(now);
            tenantRepository.save(tenant);
            recordHistory(tenant, "subscription.cancelled", tenant.getColony(), 0L, currencyOf(tenant), intervalOf(tenant), "CANCELED",
                    "Subscription cancelled immediately");
            Map<String, Object> out = status(tenant);
            out.put("message", "Subscription cancelled. Access stops now.");
            return out;
        }
        Instant endsAt = tenant.getSubscriptionEndsAt();
        if (endsAt == null || !endsAt.isAfter(now)) {
            endsAt = now.plus(30, ChronoUnit.DAYS);
            tenant.setSubscriptionEndsAt(endsAt);
        }
        stripeCancel(tenant, false);
        tenant.setSubscriptionCancelAtPeriodEnd(true);
        tenantRepository.save(tenant);
        recordHistory(tenant, "subscription.cancel_scheduled", tenant.getColony(),
                currentAmount(tenant), currencyOf(tenant), intervalOf(tenant), "PENDING",
                "Cancellation scheduled; access until " + endsAt);
        Map<String, Object> out = status(tenant);
        out.put("message", "Subscription will stop on " + endsAt
                + ". You keep access until then and can resume anytime before that.");
        return out;
    }

    @Transactional
    public Map<String, Object> resumeSubscription(Tenant tenant) {
        if (!tenant.isSubscriptionCancelAtPeriodEnd()) {
            throw new IllegalArgumentException("No scheduled cancellation to resume from.");
        }
        if (tenant.getSubscriptionEndsAt() != null
                && !tenant.getSubscriptionEndsAt().isAfter(Instant.now())) {
            throw new IllegalArgumentException("The subscription period has already ended.");
        }
        stripeResume(tenant);
        tenant.setSubscriptionCancelAtPeriodEnd(false);
        tenant.setSubscriptionCancelledAt(null);
        tenant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
        tenantRepository.save(tenant);
        recordHistory(tenant, "subscription.resumed", tenant.getColony(),
                currentAmount(tenant), currencyOf(tenant), intervalOf(tenant), "ACTIVE", "Scheduled cancellation withdrawn; subscription resumed");
        Map<String, Object> out = status(tenant);
        out.put("message", "Subscription resumed. It will renew as normal.");
        return out;
    }

    private void stripeCancel(Tenant tenant, boolean immediate) {
        if (!hasStripeSecret() || tenant.getStripeSubscriptionId() == null
                || tenant.getStripeSubscriptionId().trim().length() == 0) {
            return;
        }
        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            com.stripe.model.Subscription sub =
                    com.stripe.model.Subscription.retrieve(tenant.getStripeSubscriptionId().trim());
            if (immediate) {
                sub.cancel();
            } else {
                sub.update(com.stripe.param.SubscriptionUpdateParams.builder()
                        .setCancelAtPeriodEnd(Boolean.TRUE).build());
            }
        } catch (Exception e) {
            log.warn("Stripe subscription cancel failed ({}); stored cancellation applies",
                    e.getClass().getSimpleName());
        }
    }

    private void stripeResume(Tenant tenant) {
        if (!hasStripeSecret() || tenant.getStripeSubscriptionId() == null
                || tenant.getStripeSubscriptionId().trim().length() == 0) {
            return;
        }
        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            com.stripe.model.Subscription sub =
                    com.stripe.model.Subscription.retrieve(tenant.getStripeSubscriptionId().trim());
            sub.update(com.stripe.param.SubscriptionUpdateParams.builder()
                    .setCancelAtPeriodEnd(Boolean.FALSE).build());
        } catch (Exception e) {
            log.warn("Stripe subscription resume failed ({})", e.getClass().getSimpleName());
        }
    }

    /**
     * Subscription history: successful payments only, newest first, top 10.
     * Checkout/portal/expired/pending/cancel noise is hidden (pending changes have
     * their own banners); a Stripe paid invoice and the recorded renewal for the
     * same charge are deduped to one row, preferring the invoice.
     */
    @Transactional
    public Map<String, Object> history(Tenant tenant) {
        applyPendingIfDue(tenant);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        Set<String> seen = new HashSet<String>();
        for (Map<String, Object> invoice : stripeInvoiceRows(tenant)) {
            if (seen.add("invoice:" + invoice.get("id"))) {
                seen.add(paymentKey(invoice));
                rows.add(invoice);
            }
        }
        List<PaymentEvent> events = tenant.getId() == null
                ? new ArrayList<PaymentEvent>()
                : paymentEventRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        for (PaymentEvent e : events) {
            Map<String, Object> row = successfulPaymentRow(tenant, e);
            if (row == null) {
                continue;
            }
            if (seen.add(paymentKey(row))) {
                rows.add(row);
            }
        }
        Collections.sort(rows, new Comparator<Map<String, Object>>() {
            @Override
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                Instant da = parseInstant(a.get("date"));
                Instant db = parseInstant(b.get("date"));
                if (da == null && db == null) return 0;
                if (da == null) return 1;
                if (db == null) return -1;
                return db.compareTo(da);
            }
        });
        if (rows.size() > 10) {
            rows = new ArrayList<Map<String, Object>>(rows.subList(0, 10));
        }
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("tenant", tenant.getCode());
        out.put("history", rows);
        return out;
    }

    /** Row only when the event proves money was successfully paid; otherwise null. */
    private Map<String, Object> successfulPaymentRow(Tenant tenant, PaymentEvent e) {
        String type = e.getEventType() == null ? "" : e.getEventType();
        boolean recordedRenewal = "payment.renewed".equals(type);
        boolean legacySuccess = "invoice.paid".equals(type)
                || "payment_intent.succeeded".equals(type)
                || "charge.succeeded".equals(type)
                || "checkout.session.completed".equals(type);
        if (!recordedRenewal && !legacySuccess) {
            return null;
        }
        Map<String, Object> row = historyRow(e);
        Object amount = row.get("amount");
        if (recordedRenewal) {
            String status = String.valueOf(row.get("status"));
            if (!"ACTIVE".equalsIgnoreCase(status) && !"PAID".equalsIgnoreCase(status)) {
                return null;
            }
            if (!(amount instanceof Number) || ((Number) amount).longValue() <= 0L) {
                return null;
            }
        } else if (amount instanceof Number && ((Number) amount).longValue() <= 0L) {
            return null;
        }
        String colony = String.valueOf(row.get("colony"));
        if (!"sprout".equals(colony) && !"grove".equals(colony) && !"canopy".equals(colony)) {
            row.put("colony", tenant.getColony());
        }
        row.put("status", "PAID");
        if (legacySuccess) {
            row.put("message", "Subscription payment successful");
        }
        return row;
    }

    /** Same charge seen as invoice + recorded renewal collapses to one row. */
    private static String paymentKey(Map<String, Object> row) {
        Instant date = parseInstant(row.get("date"));
        String day = date == null ? "" : date.toString().substring(0, 10);
        return "payment:" + day + ":" + row.get("currency") + ":" + row.get("amount") + ":" + row.get("colony");
    }

    private static Instant parseInstant(Object value) {
        if (value == null) return null;
        try {
            return Instant.parse(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, Object> historyRow(PaymentEvent e) {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("type", e.getEventType());
        row.put("date", e.getCreatedAt() == null ? null : e.getCreatedAt().toString());
        String payload = e.getPayloadJson() == null ? "" : e.getPayloadJson();
        row.put("colony", jsonField(payload, "colony", e.getExternalEventId()));
        // New rows carry amount+currency (MYR). Legacy rows only have amountUsd: label them USD, never relabel as RM.
        String amount = jsonField(payload, "amount", null);
        String currency = jsonField(payload, "currency", null);
        String amountUsd = jsonField(payload, "amountUsd", null);
        String amountRm = jsonField(payload, "amountRm", null);
        if (amount == null) {
            amount = amountRm != null ? amountRm : amountUsd;
        }
        if (currency == null) {
            currency = amountRm != null ? "MYR" : "USD";
        }
        row.put("amount", amount == null ? null : Long.valueOf(amount));
        row.put("currency", currency);
        row.put("interval", jsonField(payload, "interval", "month"));
        row.put("amountUsd", amountUsd == null ? null : Long.valueOf(amountUsd));
        row.put("amountRm", amountRm == null ? null : Long.valueOf(amountRm));
        row.put("status", jsonField(payload, "status", null));
        row.put("message", jsonField(payload, "message", e.getEventType()));
        return row;
    }

    private static String jsonField(String json, String key, String fallback) {
        String needle = "\"" + key + "\":";
        int at = json.indexOf(needle);
        if (at < 0) return fallback;
        int start = at + needle.length();
        if (start < json.length() && json.charAt(start) == '"') {
            int end = json.indexOf('"', start + 1);
            return end < 0 ? fallback : json.substring(start + 1, end);
        }
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) end++;
        return end == start ? fallback : json.substring(start, end);
    }

    private static String colonyForAmount(long amount, String currency, String fallback) {
        if ("MYR".equalsIgnoreCase(String.valueOf(currency))) {
            if (amount == 499L || amount == 4788L) return "grove";
            if (amount == 199L || amount == 1908L) return "sprout";
            return fallback;
        }
        if (amount == 999L) return "canopy";
        if (amount == 199L) return "grove";
        if (amount == 49L) return "sprout";
        return fallback;
    }

    private List<Map<String, Object>> stripeInvoiceRows(Tenant tenant) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (!hasStripeSecret() || tenant.getStripeCustomerId() == null
                || tenant.getStripeCustomerId().trim().length() == 0) {
            return rows;
        }
        try {
            Stripe.apiKey = paymentProperties.getStripe().getSecretKey();
            com.stripe.model.InvoiceCollection invoices = com.stripe.model.Invoice.list(
                    com.stripe.param.InvoiceListParams.builder()
                            .setCustomer(tenant.getStripeCustomerId().trim())
                            .setLimit(100L).build());
            for (com.stripe.model.Invoice inv : invoices.getData()) {
                // Minor units: USD cents and MYR sen both divide by 100. Currency comes from Stripe, so old USD invoices stay USD.
                long paid = inv.getAmountPaid() == null ? 0L : inv.getAmountPaid().longValue() / 100L;
                if (!"paid".equalsIgnoreCase(String.valueOf(inv.getStatus())) || paid <= 0L) {
                    continue;
                }
                String currency = inv.getCurrency() == null ? "USD" : inv.getCurrency().trim().toUpperCase();
                Map<String, Object> row = new HashMap<String, Object>();
                row.put("id", inv.getId());
                row.put("type", "payment.invoice");
                row.put("date", inv.getCreated() == null ? null
                        : Instant.ofEpochSecond(inv.getCreated().longValue()).toString());
                row.put("colony", colonyForAmount(paid, currency, tenant.getColony()));
                row.put("amount", Long.valueOf(paid));
                row.put("currency", currency);
                row.put("amountUsd", "USD".equals(currency) ? Long.valueOf(paid) : null);
                row.put("amountRm", "MYR".equals(currency) ? Long.valueOf(paid) : null);
                row.put("status", "PAID");
                row.put("message", "Subscription payment successful");
                rows.add(row);
            }
        } catch (Exception e) {
            log.warn("Stripe invoice history failed ({})", e.getClass().getSimpleName());
        }
        return rows;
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
        return activateWithoutCharge(tenant, plan, "month", null);
    }

    private Map<String, Object> activateWithoutCharge(Tenant tenant, SubscriptionPlan plan,
                                                      String intervalRaw, String reason) {
        String interval = normalizeInterval(intervalRaw);
        Instant endsAt = Instant.now().plus("year".equals(interval) ? 365 : 30, ChronoUnit.DAYS);
        tenant.setSubscriptionPlan(plan);
        rememberColony(tenant, plan);
        tenant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
        tenant.setBillingCurrency("MYR");
        tenant.setBillingInterval(interval);
        tenant.setSubscriptionEndsAt(endsAt);
        tenantRepository.save(tenant);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("tenant", tenant.getCode());
        out.put("plan", plan.name());
        out.put("colony", tenant.getColony());
        out.put("status", SubscriptionStatus.ACTIVE.name());
        out.put("currency", "MYR");
        out.put("interval", interval);
        out.put("amountRm", Long.valueOf(priceRmCharge(tenant.getColony(), interval)));
        out.put("endsAt", endsAt.toString());
        out.put("activeUntil", endsAt.toString());
        out.put("charged", Boolean.FALSE);
        out.put("provider", "MOCK");
        out.put("stripeMyrConfigured", Boolean.valueOf(stripeMyrConfigured()));
        out.put("message", (reason == null ? "" : reason + " ")
                + localeService.msg("billing.active", tenant.getLocale())
                + " " + plan.name() + " is active until " + endsAt.toString()
                + " at RM" + priceRmCharge(tenant.getColony(), interval) + " per " + interval
                + ". No card was charged.");
        saveEvent(tenant.getId(), PaymentProvider.MOCK, "mock_checkout", plan.name());
        recordHistory(tenant, "plan.started", tenant.getColony(),
                Math.max(0L, priceRmCharge(tenant.getColony(), interval)), "MYR", interval,
                "ACTIVE", plan.name() + " activated (no card charged)");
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

    /** New checkouts use MYR price ids only (env override, else DB-persisted auto-created). Legacy USD ids are never a fallback. */
    private String myrPriceId(SubscriptionPlan plan, String interval) {
        if (stripePriceSyncService != null) {
            return stripePriceSyncService.resolvedPriceId(plan, normalizeInterval(interval));
        }
        boolean yearly = "year".equals(normalizeInterval(interval));
        if (plan == SubscriptionPlan.GROWTH) {
            return yearly ? paymentProperties.getStripe().getPriceGroveYearlyMyr()
                    : paymentProperties.getStripe().getPriceGroveMonthlyMyr();
        }
        if (plan == SubscriptionPlan.STARTER) {
            return yearly ? paymentProperties.getStripe().getPriceSproutYearlyMyr()
                    : paymentProperties.getStripe().getPriceSproutMonthlyMyr();
        }
        return null;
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
