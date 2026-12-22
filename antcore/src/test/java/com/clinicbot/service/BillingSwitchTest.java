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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Billing switch pop-out: downgrade next cycle, cancel/resume, history. */
class BillingSwitchTest {

    private final List<PaymentEvent> events = new ArrayList<PaymentEvent>();
    private Tenant tenant;
    private SubscriptionBillingService billing;

    private SubscriptionBillingService service(String colony, Instant endsAt) {
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("demo");
        tenant.setColony(colony);
        tenant.setSubscriptionStatus(SubscriptionStatus.ACTIVE);
        tenant.setSubscriptionEndsAt(endsAt);
        TenantRepository tenants = mock(TenantRepository.class);
        when(tenants.findByCode("demo")).thenReturn(Optional.of(tenant));
        when(tenants.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
        PaymentEventRepository payments = mock(PaymentEventRepository.class);
        when(payments.save(any(PaymentEvent.class))).thenAnswer(inv -> {
            PaymentEvent e = inv.getArgument(0);
            events.add(0, e);
            return e;
        });
        when(payments.findByTenantIdOrderByCreatedAtDesc(7L)).thenAnswer(inv -> new ArrayList<PaymentEvent>(events));
        LocaleService locale = mock(LocaleService.class);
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
}
