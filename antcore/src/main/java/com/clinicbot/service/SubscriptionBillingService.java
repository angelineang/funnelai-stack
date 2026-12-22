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
import java.util.ArrayList;
import java.util.HashMap;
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
        recordHistory(tenant, "payment.renewed", tenant.getColony(), priceUsdForColony(tenant.getColony()),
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
            recordHistory(tenant, "subscription.cancelled", tenant.getColony(), 0L, "CANCELED",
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

    static long priceUsdForColony(String colony) {
        if ("canopy".equals(colony)) return 999L;
        if ("grove".equals(colony)) return 199L;
        if ("sprout".equals(colony)) return 49L;
        return 0L;
    }

    /**
     * Switch plan from the Billing pop-out. Upgrade: immediate (Stripe checkout, prorated by
     * Stripe; mock activates now). Downgrade while a paid cycle is still running: recorded as
     * pending and applied at cycle end, with a Stripe schedule / cancel-at-period-end attempted
     * first when Stripe is integrated; the stored pending record is the fallback and the source
     * the portal banner reads.
     */
    @Transactional
    public Map<String, Object> switchPlan(Tenant tenant, String targetColonyRaw) {
        applyPendingIfDue(tenant);
        String target = normalizeColony(targetColonyRaw);
        String current = tenant.getColony();
        if (target.equals(current)) {
            throw new IllegalArgumentException("You are already on the " + target + " plan.");
        }
        if (colonyRank(target) > colonyRank(current)) {
            clearPending(tenant, false);
            Map<String, Object> out = createCheckout(tenant.getCode(), planForColony(target));
            out.put("changeType", "upgrade");
            out.put("message", out.get("checkoutUrl") != null
                    ? "Upgrade to " + target + " takes effect immediately after checkout; Stripe prorates the difference."
                    : String.valueOf(out.get("message")));
            recordHistory(tenant, "plan.upgraded", target, priceUsdForColony(target), "ACTIVE",
                    "Upgraded from " + current + " to " + target);
            return out;
        }
        Instant now = Instant.now();
        Instant endsAt = tenant.getSubscriptionEndsAt();
        boolean cycleRunning = tenant.hasActiveSubscription() && endsAt != null && endsAt.isAfter(now)
                && colonyRank(current) > 0;
        if (!cycleRunning) {
            applyColony(tenant, target, now);
            recordHistory(tenant, "plan.downgrade_applied", target, priceUsdForColony(target), "ACTIVE",
                    "Downgraded from " + current + " to " + target + " immediately (no paid cycle running)");
            Map<String, Object> out = status(tenant);
            out.put("changeType", "downgrade");
            out.put("message", "Downgraded to " + target + " now.");
            return out;
        }
        tenant.setPendingColony(target);
        tenant.setPendingPlanEffectiveAt(endsAt);
        String stripeNote = scheduleStripeDowngrade(tenant, target, endsAt);
        tenantRepository.save(tenant);
        recordHistory(tenant, "plan.downgrade_scheduled", target, priceUsdForColony(target), "PENDING",
                "Downgrade from " + current + " to " + target + " scheduled for " + endsAt + stripeNote);
        Map<String, Object> out = status(tenant);
        out.put("changeType", "downgrade");
        out.put("message", "You still have an ongoing " + current + " subscription until " + endsAt
                + ". Downgrade to " + target + " takes effect from the next cycle.");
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
                priceUsdForColony(tenant.getColony()), "ACTIVE",
                "Pending downgrade to " + pending + " cancelled; staying on " + tenant.getColony());
        Map<String, Object> out = status(tenant);
        out.put("message", "Pending downgrade cancelled. You stay on " + tenant.getColony() + ".");
        return out;
    }

    private void clearPending(Tenant tenant, boolean save) {
        tenant.setPendingColony(null);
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
        String target = tenant.getPendingColony();
        String from = tenant.getColony();
        clearPending(tenant, false);
        applyColony(tenant, target, effective);
        recordHistory(tenant, "plan.downgrade_applied", target, priceUsdForColony(target), "ACTIVE",
                "Downgrade from " + from + " to " + target + " applied at cycle end");
        return true;
    }

    private void applyColony(Tenant tenant, String colony, Instant cycleStart) {
        tenant.setColony(colony);
        tenant.setSubscriptionPlan(planForColony(colony));
        tenant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
        tenant.setSubscriptionEndsAt(cycleStart.plus(30, ChronoUnit.DAYS));
        if ("free".equals(colony)) {
            tenant.setStripeSubscriptionId(null);
        }
        tenantRepository.save(tenant);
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
        String payload = "{\"colony\":\"" + colony + "\",\"amountUsd\":" + amountUsd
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
            recordHistory(tenant, "subscription.cancelled", tenant.getColony(), 0L, "CANCELED",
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
                priceUsdForColony(tenant.getColony()), "PENDING",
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
                priceUsdForColony(tenant.getColony()), "ACTIVE", "Scheduled cancellation withdrawn; subscription resumed");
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
     * Billing history list: recorded plan/payment events (newest first), a backfilled
     * current-subscription row when nothing is recorded yet, the pending downgrade, and
     * Stripe invoices merged in when a Stripe customer exists.
     */
    @Transactional
    public Map<String, Object> history(Tenant tenant) {
        applyPendingIfDue(tenant);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        List<PaymentEvent> events = tenant.getId() == null
                ? new ArrayList<PaymentEvent>()
                : paymentEventRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        for (PaymentEvent e : events) {
            if (rows.size() >= 100) break;
            rows.add(historyRow(e));
        }
        if (rows.isEmpty()) {
            Map<String, Object> backfill = new HashMap<String, Object>();
            backfill.put("type", "plan.started");
            backfill.put("date", tenant.getSubscriptionEndsAt() == null ? null
                    : tenant.getSubscriptionEndsAt().minus(30, ChronoUnit.DAYS).toString());
            backfill.put("colony", tenant.getColony());
            backfill.put("amountUsd", priceUsdForColony(tenant.getColony()));
            backfill.put("status", tenant.getSubscriptionStatus().name());
            backfill.put("message", "Current " + tenant.getColony() + " subscription"
                    + (tenant.getSubscriptionEndsAt() == null ? "" : ", current cycle ends " + tenant.getSubscriptionEndsAt()));
            rows.add(backfill);
        }
        if (tenant.getPendingColony() != null) {
            Map<String, Object> pending = new HashMap<String, Object>();
            pending.put("type", "plan.downgrade_scheduled");
            pending.put("date", tenant.getPendingPlanEffectiveAt() == null ? null
                    : tenant.getPendingPlanEffectiveAt().toString());
            pending.put("colony", tenant.getPendingColony());
            pending.put("amountUsd", priceUsdForColony(tenant.getPendingColony()));
            pending.put("status", "PENDING");
            pending.put("message", "Downgrade to " + tenant.getPendingColony() + " from next cycle; "
                    + tenant.getColony() + " stays active until then");
            rows.add(0, pending);
        }
        if (tenant.isSubscriptionCancelAtPeriodEnd()) {
            Map<String, Object> cancelling = new HashMap<String, Object>();
            cancelling.put("type", "subscription.cancel_scheduled");
            cancelling.put("date", tenant.getSubscriptionEndsAt() == null ? null
                    : tenant.getSubscriptionEndsAt().toString());
            cancelling.put("colony", tenant.getColony());
            cancelling.put("amountUsd", Long.valueOf(0L));
            cancelling.put("status", "PENDING");
            cancelling.put("message", "Subscription stops at period end; access until then");
            rows.add(0, cancelling);
        }
        rows.addAll(stripeInvoiceRows(tenant));
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("tenant", tenant.getCode());
        out.put("history", rows);
        return out;
    }

    private Map<String, Object> historyRow(PaymentEvent e) {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("type", e.getEventType());
        row.put("date", e.getCreatedAt() == null ? null : e.getCreatedAt().toString());
        String payload = e.getPayloadJson() == null ? "" : e.getPayloadJson();
        row.put("colony", jsonField(payload, "colony", e.getExternalEventId()));
        String amount = jsonField(payload, "amountUsd", null);
        row.put("amountUsd", amount == null ? null : Long.valueOf(amount));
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
                            .setLimit(24L).build());
            for (com.stripe.model.Invoice inv : invoices.getData()) {
                Map<String, Object> row = new HashMap<String, Object>();
                row.put("type", "payment.invoice");
                row.put("date", inv.getCreated() == null ? null
                        : Instant.ofEpochSecond(inv.getCreated().longValue()).toString());
                row.put("colony", tenant.getColony());
                row.put("amountUsd", inv.getAmountPaid() == null ? null
                        : Long.valueOf(inv.getAmountPaid().longValue() / 100L));
                row.put("status", inv.getStatus() == null ? null : inv.getStatus().toUpperCase());
                row.put("message", "Stripe invoice " + inv.getId());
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
        recordHistory(tenant, "plan.started", tenant.getColony(), priceUsdForColony(tenant.getColony()),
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
