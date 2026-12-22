package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.CustomerPayment;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.CustomerPaymentRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaCampaignRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Deposit/full customer payments: approved amount, mock-explicit, revenue, bot gate. */
class CustomerPaymentTest {

    private final List<CustomerPayment> store = new ArrayList<CustomerPayment>();
    private final AtomicLong ids = new AtomicLong(1L);
    private Tenant tenant;
    private CustomerPaymentService service;

    private CustomerPaymentService service(boolean mockPayment) {
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("demo");
        tenant.setName("Demo");
        CustomerPaymentRepository payments = mock(CustomerPaymentRepository.class);
        when(payments.save(any(CustomerPayment.class))).thenAnswer(inv -> {
            CustomerPayment p = inv.getArgument(0);
            if (p.getId() == null) {
                p.setId(ids.getAndIncrement());
                store.add(0, p);
            }
            return p;
        });
        when(payments.findByTenantIdOrderByCreatedAtDesc(7L))
                .thenAnswer(inv -> new ArrayList<CustomerPayment>(store));
        when(payments.findByTenantIdAndLeadIdOrderByCreatedAtDesc(anyLong(), anyLong()))
                .thenAnswer(inv -> {
                    List<CustomerPayment> out = new ArrayList<CustomerPayment>();
                    for (CustomerPayment p : store) {
                        if (inv.getArgument(1).equals(p.getLeadId())) out.add(p);
                    }
                    return out;
                });
        when(payments.findByTenantIdAndWaUserOrderByCreatedAtDesc(anyLong(), anyString()))
                .thenAnswer(inv -> {
                    List<CustomerPayment> out = new ArrayList<CustomerPayment>();
                    for (CustomerPayment p : store) {
                        if (inv.getArgument(1).equals(p.getWaUser())) out.add(p);
                    }
                    return out;
                });
        when(payments.findByIdAndTenantId(anyLong(), anyLong())).thenAnswer(inv -> {
            for (CustomerPayment p : store) {
                if (inv.getArgument(0).equals(p.getId())) return Optional.of(p);
            }
            return Optional.empty();
        });
        TenantRepository tenants = mock(TenantRepository.class);
        when(tenants.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tenants.findByCode("demo")).thenReturn(Optional.of(tenant));
        LeadRepository leads = mock(LeadRepository.class);
        Lead lead = new Lead();
        lead.setId(11L);
        lead.setTenantId(7L);
        lead.setWaUser("60123456789");
        lead.setName("Mei");
        when(leads.findById(11L)).thenReturn(Optional.of(lead));
        when(leads.findByTenantIdAndWaUser(7L, "60123456789")).thenReturn(Optional.of(lead));
        AppProperties props = new AppProperties();
        props.setPublicBaseUrl("https://antcore.ai");
        props.getMockPayment().setEnabled(mockPayment);
        service = new CustomerPaymentService(payments, tenants, leads,
                mock(BookingRequestRepository.class), mock(PromotionRepository.class),
                mock(WaCampaignRepository.class),
                new ModelKeyCrypto("test-encryption-secret-123", ""), props);
        return service;
    }

    private Map<String, Object> body(Object amountRm) {
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("amountRm", amountRm);
        body.put("kind", "DEPOSIT");
        body.put("totalRm", "200");
        body.put("leadId", 11L);
        body.put("title", "Facial deposit");
        return body;
    }

    @Test
    void unconfiguredStripeIsClearSetupErrorNotFakeSuccess() {
        service(false);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.create(tenant, "owner@demo.my", body("60")));
        assertTrue(ex.getMessage().contains("Stripe is not set up"));
        assertTrue(store.isEmpty() || store.get(0).getCheckoutUrl() == null);
        Map<String, Object> config = service.configStatus(tenant);
        assertEquals(Boolean.FALSE, config.get("configured"));
        assertEquals("https://antcore.ai/api/payments/webhook/demo", config.get("webhookUrl"));
        assertTrue(String.valueOf(config.get("setupSteps")).contains("whsec_"));
    }

    @Test
    void mockLinkOnlyWhenExplicitAndBotSendsApprovedAmountOnly() {
        service(true);
        Map<String, Object> created = service.create(tenant, "owner@demo.my", body("60"));
        assertEquals(Boolean.TRUE, created.get("mock"));
        assertEquals(60.0d, ((Number) created.get("amountRm")).doubleValue(), 0.001d);
        assertEquals(60.0d, ((Number) created.get("approvedAmountRm")).doubleValue(), 0.001d);
        Lead lead = new Lead();
        lead.setId(11L);
        String reply = service.botPaymentReply(tenant, lead, "60123456789", "en");
        assertTrue(reply.contains("RM60.00"), reply);
        assertTrue(reply.contains(String.valueOf(created.get("checkoutUrl"))), reply);
        assertTrue(reply.contains("demo link"), reply);
        // Tampered amount != approved amount: bot must not send the link.
        store.get(0).setAmountSen(99900L);
        String blocked = service.botPaymentReply(tenant, lead, "60123456789", "en");
        assertFalse(blocked.contains("checkout"), blocked);
        assertTrue(blocked.contains("team will confirm the exact amount"), blocked);
        assertTrue(service.botPaymentReply(tenant, lead, "60123456789", "zh").contains("团队"));
        assertTrue(service.botPaymentReply(tenant, lead, "60123456789", "ms").contains("pasukan"));
    }

    @Test
    void noApprovedLinkBotNeverInventsAmount() {
        service(true);
        String reply = service.botPaymentReply(tenant, null, "60999999999", "en");
        assertTrue(reply.contains("team will confirm the exact amount first"), reply);
        assertFalse(reply.contains("RM"), reply);
        assertEquals(ReplyIntent.PAYMENT, ReplyIntent.classify("Can I pay deposit? send payment link"));
        assertEquals(ReplyIntent.PAYMENT, ReplyIntent.classify("我想付定金"));
        assertEquals(ReplyIntent.COMPLAINT, ReplyIntent.classify("I want a refund"));
    }

    @Test
    void mockCompleteRefundCancelAndRevenueExcludesMock() {
        service(true);
        Map<String, Object> created = service.create(tenant, "owner@demo.my", body("60"));
        Long id = ((Number) created.get("id")).longValue();
        Map<String, Object> paid = service.mockComplete(tenant, id);
        assertEquals(CustomerPayment.PAID, paid.get("status"));
        // Mock money is never revenue.
        assertEquals(0.0d, ((Number) service.revenueSummary(tenant).get("totalRm")).doubleValue(), 0.001d);
        Map<String, Object> refunded = service.refund(tenant, id, "20");
        assertEquals(CustomerPayment.PARTIALLY_REFUNDED, refunded.get("status"));
        assertEquals(40.0d, ((Number) refunded.get("netRm")).doubleValue(), 0.001d);
        assertThrows(IllegalArgumentException.class, () -> service.cancel(tenant, id));

        Map<String, Object> second = service.create(tenant, "owner@demo.my", body("50"));
        Long secondId = ((Number) second.get("id")).longValue();
        assertEquals(CustomerPayment.CANCELLED, service.cancel(tenant, secondId).get("status"));
        assertThrows(IllegalArgumentException.class, () -> service.refund(tenant, secondId, null));
    }

    @Test
    void realRevenueIsPaidMinusRefunded() {
        service(false);
        CustomerPayment paid = new CustomerPayment();
        paid.setId(99L);
        paid.setTenantId(7L);
        paid.setTitle("Booking deposit");
        paid.setAmountSen(10000L);
        paid.setApprovedAmountSen(10000L);
        paid.setRefundedSen(2500L);
        paid.setStatus(CustomerPayment.PARTIALLY_REFUNDED);
        paid.setPurpose(CustomerPayment.PURPOSE_BOOKING);
        paid.setPaidAt(Instant.now());
        store.add(paid);
        Map<String, Object> revenue = service.revenueSummary(tenant);
        assertEquals(75.0d, ((Number) revenue.get("totalRm")).doubleValue(), 0.001d);
        assertEquals(75.0d, ((Number) revenue.get("monthRm")).doubleValue(), 0.001d);
        assertEquals(75.0d, ((Number) revenue.get("todayRm")).doubleValue(), 0.001d);
        assertTrue(revenue.get("revenueByMonth") instanceof List);
    }

    @Test
    void configValidatesKeysEncryptsAndNeverReturnsThem() {
        service(false);
        assertThrows(IllegalArgumentException.class,
                () -> service.saveConfig(tenant, "pk_live_nope", null, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> service.saveConfig(tenant, null, "not-a-secret", null, null));
        Map<String, Object> out = service.saveConfig(tenant, "sk_test_example", "whsec_example",
                Arrays.asList("fpx", "grabpay", "bogus"), Integer.valueOf(50));
        assertEquals(Boolean.TRUE, out.get("configured"));
        assertEquals(Arrays.asList("card", "fpx", "grabpay"), out.get("methods"));
        assertEquals(Integer.valueOf(50), out.get("depositPercent"));
        assertFalse(String.valueOf(out).contains("sk_test_example"));
        assertFalse(tenant.getStripePaymentsSecretEnc().contains("sk_test_example"));
        assertTrue(tenant.getStripePaymentsSecretEnc().startsWith("enc:"));
    }

    @Test
    void webhookRejectsBadSignature() {
        service(false);
        service.saveConfig(tenant, "sk_test_example", "whsec_example", null, null);
        assertThrows(IllegalArgumentException.class,
                () -> service.handleWebhook("demo", "{\"type\":\"checkout.session.completed\"}", "t=1,v1=bad"));
    }

    @Test
    void amountValidation() {
        service(true);
        assertThrows(IllegalArgumentException.class, () -> service.create(tenant, "a@b.my", body("0.50")));
        assertThrows(IllegalArgumentException.class, () -> service.create(tenant, " ", body("60")));
        assertEquals(4990L, CustomerPaymentService.senFromRm("49.90"));
        assertEquals("RM1,234.50", CustomerPaymentService.rm(123450L));
    }
}
