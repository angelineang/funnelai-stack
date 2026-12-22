package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.PaymentProperties;
import com.clinicbot.domain.PaymentEvent;
import com.clinicbot.domain.SubscriptionStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.PaymentEventRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Billing switch pop-out: downgrade next cycle, cancel/resume, history. */
class BillingSwitchTest {

    private final List<PaymentEvent> events = new ArrayList<PaymentEvent>();
    private Tenant tenant;
    private SubscriptionBillingService billing;
    private TenantRepository tenants;
    private PaymentEventRepository payments;
    private LocaleService locale;

    private SubscriptionBillingService service(String colony, Instant endsAt) {
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("demo");
        tenant.setColony(colony);
        tenant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
        tenant.setSubscriptionEndsAt(endsAt);
        tenants = mock(TenantRepository.class);
        when(tenants.findByCode("demo")).thenReturn(Optional.of(tenant));
        when(tenants.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
        payments = mock(PaymentEventRepository.class);
        when(payments.save(any(PaymentEvent.class))).thenAnswer(inv -> {
            PaymentEvent e = inv.getArgument(0);
            events.add(0, e);
            return e;
        });
        when(payments.findByTenantIdOrderByCreatedAtDesc(7L)).thenAnswer(inv -> new ArrayList<PaymentEvent>(events));
        locale = mock(LocaleService.class);
        when(locale.msg(any(), any())).thenReturn("active");
        billing = new SubscriptionBillingService(tenants, payments, new PaymentProperties(),
                new AppProperties(), locale, mock(TelemetryService.class));
        return billing;
    }

    @Test
    void downgradeWaitsForNextCycleThenApplies() {
        Instant endsAt = Instant.now().plus(10, ChronoUnit.DAYS);
        service("canopy", endsAt);
        Map<String, Object> out = billing.switchPlan(tenant, "free");
        assertEquals("canopy", tenant.getColony());
        assertEquals("free", tenant.getPendingColony());
        assertEquals(endsAt, tenant.getPendingPlanEffectiveAt());
        assertEquals("free", out.get("pendingColony"));

        tenant.setPendingPlanEffectiveAt(Instant.now().minus(1, ChronoUnit.HOURS));
        assertTrue(billing.applyPendingIfDue(tenant));
        assertEquals("free", tenant.getColony());
        assertNull(tenant.getPendingColony());
    }

    @Test
    void cancelPendingDowngradeKeepsPlan() {
        service("grove", Instant.now().plus(5, ChronoUnit.DAYS));
        billing.switchPlan(tenant, "sprout");
        billing.cancelPendingDowngrade(tenant);
        assertEquals("grove", tenant.getColony());
        assertNull(tenant.getPendingColony());
    }

    @Test
    void upgradeAppliesImmediatelyInMockMode() {
        service("sprout", Instant.now().plus(5, ChronoUnit.DAYS));
        Map<String, Object> out = billing.switchPlan(tenant, "grove");
        assertEquals("upgrade", out.get("changeType"));
        assertEquals("grove", tenant.getColony());
    }

    @Test
    void cancelAtPeriodEndThenResume() {
        Instant endsAt = Instant.now().plus(12, ChronoUnit.DAYS);
        service("canopy", endsAt);
        Map<String, Object> out = billing.cancelSubscription(tenant, false);
        assertEquals(Boolean.TRUE, out.get("cancelAtPeriodEnd"));
        assertEquals(SubscriptionStatus.ACTIVE, tenant.getSubscriptionStatus());
        assertTrue(billing.canUseBot(tenant) || tenant.hasActiveSubscription());

        billing.resumeSubscription(tenant);
        assertFalse(tenant.isSubscriptionCancelAtPeriodEnd());
        assertEquals(SubscriptionStatus.ACTIVE, tenant.getSubscriptionStatus());
    }

    @Test
    void cancelAtPeriodEndStopsAccessWhenDueAndImmediateStopsNow() {
        service("sprout", Instant.now().minus(1, ChronoUnit.HOURS));
        tenant.setSubscriptionCancelAtPeriodEnd(true);
        assertTrue(billing.expireIfDue(tenant));
        assertEquals(SubscriptionStatus.CANCELED, tenant.getSubscriptionStatus());

        service("sprout", Instant.now().plus(9, ChronoUnit.DAYS));
        billing.cancelSubscription(tenant, true);
        assertEquals(SubscriptionStatus.CANCELED, tenant.getSubscriptionStatus());
        assertFalse(tenant.hasActiveSubscription());
    }

    private void addEvent(String type, Instant at, String payload) {
        PaymentEvent e = new PaymentEvent();
        e.setTenantId(7L);
        e.setEventType(type);
        e.setExternalEventId("sprout");
        e.setPayloadJson(payload);
        e.setCreatedAt(at);
        events.add(e);
    }

    @Test
    void historyShowsOnlySuccessfulPaymentsTop10Descending() {
        service("canopy", Instant.now().plus(20, ChronoUnit.DAYS));
        Instant now = Instant.now();
        // Noise Angeline saw: checkout/portal/expired/pending must not show.
        addEvent("checkout.session.created", now, "cs_test");
        addEvent("billing.portal", now, "bps_test");
        addEvent("subscription.expired", now, "demo");
        addEvent("plan.downgrade_scheduled", now,
                "{\"colony\":\"grove\",\"amountUsd\":199,\"status\":\"PENDING\",\"message\":\"pending\"}");
        addEvent("plan.started", now,
                "{\"colony\":\"canopy\",\"amountUsd\":999,\"status\":\"ACTIVE\",\"message\":\"no card charged\"}");
        // 12 successful payments, oldest first in the store; duplicate same day/amount dedupes.
        for (int i = 12; i >= 1; i--) {
            addEvent("payment.renewed", now.minus(i, ChronoUnit.DAYS),
                    "{\"colony\":\"grove\",\"amountUsd\":199,\"status\":\"ACTIVE\",\"message\":\"paid\"}");
        }
        addEvent("payment.renewed", now.minus(1, ChronoUnit.DAYS),
                "{\"colony\":\"grove\",\"amountUsd\":199,\"status\":\"ACTIVE\",\"message\":\"paid duplicate\"}");

        List<?> rows = (List<?>) billing.history(tenant).get("history");
        assertEquals(10, rows.size());
        Map<?, ?> first = (Map<?, ?>) rows.get(0);
        assertEquals("payment.renewed", first.get("type"));
        assertEquals("PAID", first.get("status"));
        assertEquals(199L, first.get("amountUsd"));
        Instant prev = Instant.parse(String.valueOf(first.get("date")));
        for (Object r : rows) {
            Map<?, ?> row = (Map<?, ?>) r;
            assertEquals("PAID", row.get("status"));
            Instant at = Instant.parse(String.valueOf(row.get("date")));
            assertFalse(at.isAfter(prev));
            prev = at;
        }
    }

    @Test
    void historyEmptyWhenNoSuccessfulPayment() {
        service("canopy", Instant.now().plus(20, ChronoUnit.DAYS));
        billing.switchPlan(tenant, "grove");
        List<?> rows = (List<?>) billing.history(tenant).get("history");
        assertEquals(0, rows.size());
    }

    @Test
    void rmPricingYearlyDiscountAndAlignedLimits() {
        assertEquals(199L, SubscriptionBillingService.priceRmMonthly("sprout"));
        assertEquals(499L, SubscriptionBillingService.priceRmMonthly("grove"));
        assertEquals(159L, SubscriptionBillingService.priceRmYearlyMonthly("sprout"));
        assertEquals(399L, SubscriptionBillingService.priceRmYearlyMonthly("grove"));
        assertEquals(1908L, SubscriptionBillingService.priceRmCharge("sprout", "year"));
        assertEquals(4788L, SubscriptionBillingService.priceRmCharge("grove", "year"));
        assertEquals(-1L, SubscriptionBillingService.priceRmCharge("canopy", "month"));
        service("grove", Instant.now().plus(5, ChronoUnit.DAYS));
        assertEquals(1, billing.channelLimit(com.clinicbot.domain.SubscriptionPlan.TRIAL));
        assertEquals(3, billing.channelLimit(com.clinicbot.domain.SubscriptionPlan.STARTER));
        assertEquals(10, billing.channelLimit(com.clinicbot.domain.SubscriptionPlan.GROWTH));
        assertEquals(50, billing.channelLimit(com.clinicbot.domain.SubscriptionPlan.AGENCY));
        Map<String, Object> status = billing.status(tenant);
        assertEquals("MYR", status.get("currency"));
        assertEquals(Boolean.FALSE, status.get("grandfatheredUsd"));
        assertEquals(Boolean.FALSE, status.get("stripeMyrConfigured"));
    }

    @Test
    void agencyIsContactSalesNeverCheckout() {
        service("grove", Instant.now().plus(5, ChronoUnit.DAYS));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> billing.switchPlan(tenant, "canopy", "month"));
        assertTrue(ex.getMessage().contains("Contact sales"));
        assertEquals("grove", tenant.getColony());
        assertNull(tenant.getPendingColony());
    }

    @Test
    void grandfatheredUsdSwitchIsPendingNoSurpriseChargeThenExplicitCheckout() {
        Instant endsAt = Instant.now().plus(10, ChronoUnit.DAYS);
        service("sprout", endsAt);
        tenant.setStripeSubscriptionId("sub_legacy_usd");
        Map<String, Object> status = billing.status(tenant);
        assertEquals(Boolean.TRUE, status.get("grandfatheredUsd"));
        assertEquals("USD", status.get("currency"));
        assertEquals(49L, status.get("legacyUsdMonthly"));

        Map<String, Object> out = billing.switchPlan(tenant, "grove", "year");
        assertEquals("sprout", tenant.getColony());
        assertEquals("grove", tenant.getPendingColony());
        assertEquals("year", tenant.getPendingInterval());
        assertEquals(endsAt, tenant.getPendingPlanEffectiveAt());
        assertTrue(String.valueOf(out.get("message")).contains("No charge now"));
        assertNull(out.get("checkoutUrl"));

        // Due pending RM switch is not auto-applied free; it waits for explicit checkout.
        tenant.setPendingPlanEffectiveAt(Instant.now().minus(1, ChronoUnit.HOURS));
        assertFalse(billing.applyPendingIfDue(tenant));
        assertEquals("sprout", tenant.getColony());
        assertEquals(Boolean.TRUE, billing.status(tenant).get("pendingCheckoutDue"));

        Map<String, Object> done = billing.switchPlan(tenant, "grove", "year");
        assertEquals("grove", tenant.getColony());
        assertEquals("MYR", tenant.getBillingCurrency());
        assertEquals("year", tenant.getBillingInterval());
        assertEquals(Boolean.FALSE, done.get("charged"));
        assertNull(tenant.getPendingColony());
    }

    @Test
    void intervalChangeWaitsForCycleEnd() {
        Instant endsAt = Instant.now().plus(8, ChronoUnit.DAYS);
        service("sprout", endsAt);
        tenant.setBillingCurrency("MYR");
        tenant.setBillingInterval("month");
        Map<String, Object> out = billing.switchPlan(tenant, "sprout", "year");
        assertEquals("pending-switch", out.get("changeType"));
        assertEquals("sprout", tenant.getPendingColony());
        assertEquals("year", tenant.getPendingInterval());
        assertEquals("month", tenant.getBillingInterval());
    }

    @Test
    void historyLabelsNewRmAndLegacyUsd() {
        service("grove", Instant.now().plus(20, ChronoUnit.DAYS));
        Instant now = Instant.now();
        addEvent("payment.renewed", now.minus(2, ChronoUnit.DAYS),
                "{\"colony\":\"grove\",\"amountUsd\":199,\"status\":\"ACTIVE\",\"message\":\"legacy usd\"}");
        addEvent("payment.renewed", now.minus(1, ChronoUnit.DAYS),
                "{\"colony\":\"grove\",\"amount\":499,\"currency\":\"MYR\",\"amountRm\":499,\"status\":\"ACTIVE\",\"message\":\"rm\"}");
        List<?> rows = (List<?>) billing.history(tenant).get("history");
        assertEquals(2, rows.size());
        Map<?, ?> rm = (Map<?, ?>) rows.get(0);
        assertEquals(499L, rm.get("amount"));
        assertEquals("MYR", rm.get("currency"));
        Map<?, ?> usd = (Map<?, ?>) rows.get(1);
        assertEquals(199L, usd.get("amount"));
        assertEquals("USD", usd.get("currency"));
        assertEquals(199L, usd.get("amountUsd"));
    }

    @Test
    void checkoutWithoutSecretIsClearSetupErrorNotMock() {
        service("free", Instant.now().plus(5, ChronoUnit.DAYS));
        AppProperties app = new AppProperties();
        app.getMockPayment().setEnabled(false);
        SubscriptionBillingService real = new SubscriptionBillingService(tenants, payments,
                new PaymentProperties(), app, locale, mock(TelemetryService.class), null);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> real.createCheckout("demo", com.clinicbot.domain.SubscriptionPlan.STARTER, "month"));
        assertTrue(ex.getMessage().contains("STRIPE_SECRET_KEY"));
        assertTrue(ex.getMessage().contains("No charge was made"));
        assertEquals("free", tenant.getColony());
        Map<String, Object> status = real.status(tenant);
        assertEquals(Boolean.FALSE, status.get("mockPayment"));
        assertEquals(Boolean.FALSE, status.get("stripeConfigured"));
        assertEquals(Boolean.FALSE, status.get("stripeMyrConfigured"));
    }

    @Test
    void statusConfiguredAfterStripeSyncPersistsPrices() {
        service("sprout", Instant.now().plus(5, ChronoUnit.DAYS));
        PaymentProperties props = new PaymentProperties();
        props.getStripe().setSecretKey("sk_test_fake");
        com.clinicbot.domain.PlatformSetting row = new com.clinicbot.domain.PlatformSetting();
        row.setId(Long.valueOf(com.clinicbot.domain.PlatformSetting.ROW_ID));
        row.setStripeMyrPrices("{\"sprout_month\":\"price_aaaa1111\",\"sprout_year\":\"price_aaaa2222\","
                + "\"grove_month\":\"price_aaaa3333\",\"grove_year\":\"price_aaaa4444\"}");
        com.clinicbot.repository.PlatformSettingRepository settings =
                mock(com.clinicbot.repository.PlatformSettingRepository.class);
        when(settings.findById(Long.valueOf(com.clinicbot.domain.PlatformSetting.ROW_ID)))
                .thenReturn(Optional.of(row));
        StripePriceSyncService sync = new StripePriceSyncService(props, settings);
        AppProperties app = new AppProperties();
        app.getMockPayment().setEnabled(false);
        SubscriptionBillingService real = new SubscriptionBillingService(tenants, payments,
                props, app, locale, mock(TelemetryService.class), sync);
        Map<String, Object> status = real.status(tenant);
        assertEquals(Boolean.TRUE, status.get("stripeConfigured"));
        assertEquals(Boolean.TRUE, status.get("stripeMyrConfigured"));
        assertEquals("db", status.get("stripePriceSource"));
        assertEquals(Boolean.FALSE, status.get("mockPayment"));
    }
}
