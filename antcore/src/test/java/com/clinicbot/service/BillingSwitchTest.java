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

    @Test
    void historyBackfillsAndListsEventsWithPending() {
        service("canopy", Instant.now().plus(20, ChronoUnit.DAYS));
        Map<String, Object> empty = billing.history(tenant);
        List<?> rows = (List<?>) empty.get("history");
        assertEquals(1, rows.size());
        assertEquals("plan.started", ((Map<?, ?>) rows.get(0)).get("type"));

        billing.switchPlan(tenant, "grove");
        Map<String, Object> out = billing.history(tenant);
        List<?> after = (List<?>) out.get("history");
        assertEquals("plan.downgrade_scheduled", ((Map<?, ?>) after.get(0)).get("type"));
        assertEquals("PENDING", ((Map<?, ?>) after.get(0)).get("status"));
        assertTrue(after.size() >= 2);
    }
}
