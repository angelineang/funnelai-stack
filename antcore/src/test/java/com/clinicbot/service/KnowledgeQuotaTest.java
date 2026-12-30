package com.clinicbot.service;

import com.clinicbot.controller.ApiExceptionHandler;
import com.clinicbot.domain.SubscriptionPlan;
import com.clinicbot.domain.SubscriptionStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.KnowledgeChunkRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowledgeQuotaTest {

    @Test
    void twentyAllowedTwentyFirstRefusedAndDeleteFreesASlot() {
        Chunks chunks = new Chunks();
        Tenant tenant = tenant(7L, SubscriptionPlan.TRIAL, SubscriptionStatus.TRIALING, true);

        for (int i = 0; i < KnowledgeQuota.INCLUDED; i++) {
            assertEquals(1, chunks.service.ingestText(tenant, "Fact " + i, "Opening hours are 10 to 7.", "manual"));
        }
        assertEquals(KnowledgeQuota.INCLUDED, chunks.count(7L));

        KnowledgeQuotaException denied = assertThrows(KnowledgeQuotaException.class, () ->
                chunks.service.ingestText(tenant, "Fact 21", "One more item is past the included allowance.", "manual"));
        assertEquals(KnowledgeQuota.UPGRADE_MESSAGE, denied.getMessage());
        assertEquals(KnowledgeQuota.INCLUDED, chunks.count(7L));
        verify(chunks.rag, times(KnowledgeQuota.INCLUDED))
                .ingest(any(Tenant.class), anyString(), anyString(), anyString(), anyString(), anyString(), any(KnowledgeChunkMeta.class));

        chunks.counts.put(7L, Integer.valueOf(KnowledgeQuota.INCLUDED - 1));
        assertEquals(1, chunks.service.ingestText(tenant, "After delete", "A deleted row frees one slot.", "manual"));
        assertEquals(KnowledgeQuota.INCLUDED, chunks.count(7L));
    }

    @Test
    void uploadThatWouldPassTwentyStoresNothing() {
        Chunks chunks = new Chunks();
        Tenant tenant = tenant(4L, SubscriptionPlan.TRIAL, SubscriptionStatus.TRIALING, true);
        chunks.counts.put(4L, Integer.valueOf(18));

        StringBuilder text = new StringBuilder();
        for (int i = 0; i < KnowledgeIngestService.PART_CHARS * 2 + 30; i++) {
            text.append('b');
        }
        assertEquals(3, KnowledgeIngestService.split(text.toString()).size());

        assertThrows(KnowledgeQuotaException.class, () ->
                chunks.service.ingestText(tenant, "Price list", text.toString(), "prices.txt"));
        assertEquals(18, chunks.count(4L));
        verify(chunks.rag, never()).ingest(any(Tenant.class), anyString(), anyString(), anyString(), anyString(), anyString(), any(KnowledgeChunkMeta.class));
    }

    @Test
    void anotherCompanyDoesNotConsumeThisQuota() {
        Chunks chunks = new Chunks();
        Tenant companyA = tenant(1L, SubscriptionPlan.TRIAL, SubscriptionStatus.TRIALING, true);
        Tenant companyB = tenant(2L, SubscriptionPlan.TRIAL, SubscriptionStatus.TRIALING, true);
        chunks.counts.put(1L, Integer.valueOf(KnowledgeQuota.INCLUDED));

        assertThrows(KnowledgeQuotaException.class, () ->
                chunks.service.ingestText(companyA, "A", "Company A is at the included allowance.", "manual"));
        assertEquals(1, chunks.service.ingestText(companyB, "B", "Company B still has room.", "manual"));
        assertEquals(KnowledgeQuota.INCLUDED, chunks.count(1L));
        assertEquals(1, chunks.count(2L));
    }

    @Test
    void activePaidPlanMayStoreMore() {
        Chunks chunks = new Chunks();
        Tenant paid = tenant(9L, SubscriptionPlan.STARTER, SubscriptionStatus.ACTIVE, true);
        paid.setKnowledgePlan("VIP");
        chunks.counts.put(9L, Integer.valueOf(KnowledgeQuota.INCLUDED));

        assertEquals(1, chunks.service.ingestText(paid, "Paid fact", "A paid plan can store another item.", "manual"));
        assertEquals(KnowledgeQuota.INCLUDED + 1, chunks.count(9L));
    }

    @Test
    void onlyActivePaidPlansRaiseTheCap() {
        assertFalse(SubscriptionBillingService.extraKnowledge(null));
        assertFalse(SubscriptionBillingService.extraKnowledge(
                tenant(1L, SubscriptionPlan.TRIAL, SubscriptionStatus.TRIALING, true)));
        assertFalse(SubscriptionBillingService.extraKnowledge(
                tenant(1L, SubscriptionPlan.TRIAL, SubscriptionStatus.ACTIVE, true)));
        assertFalse(SubscriptionBillingService.extraKnowledge(
                tenant(1L, SubscriptionPlan.STARTER, SubscriptionStatus.PAST_DUE, true)));
        assertFalse(SubscriptionBillingService.extraKnowledge(
                tenant(1L, SubscriptionPlan.STARTER, SubscriptionStatus.CANCELED, true)));
        assertFalse(SubscriptionBillingService.extraKnowledge(
                tenant(1L, SubscriptionPlan.GROWTH, SubscriptionStatus.EXPIRED, true)));
        assertFalse(SubscriptionBillingService.extraKnowledge(
                tenant(1L, SubscriptionPlan.AGENCY, SubscriptionStatus.ACTIVE, false)));

        assertTrue(SubscriptionBillingService.extraKnowledge(
                tenant(1L, SubscriptionPlan.STARTER, SubscriptionStatus.ACTIVE, true)));
        assertTrue(SubscriptionBillingService.extraKnowledge(
                tenant(1L, SubscriptionPlan.GROWTH, SubscriptionStatus.ACTIVE, true)));
        assertTrue(SubscriptionBillingService.extraKnowledge(
                tenant(1L, SubscriptionPlan.AGENCY, SubscriptionStatus.ACTIVE, true)));
        assertTrue(SubscriptionBillingService.extraKnowledge(
                tenant(1L, SubscriptionPlan.PRO, SubscriptionStatus.ACTIVE, true)));
    }

    @Test
    void eachSaveSharesOneDocumentKeyAndReadableTitle() {
        Chunks chunks = new Chunks();
        Tenant tenant = tenant(3L, SubscriptionPlan.TRIAL, SubscriptionStatus.TRIALING, true);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < KnowledgeIngestService.PART_CHARS * 2 + 30; i++) {
            text.append('c');
        }

        assertEquals(3, chunks.service.ingestText(tenant, "Price list", text.toString(), "prices.txt"));
        assertEquals(1, chunks.service.ingestText(tenant, "Price list", "A second save stays its own record.", "prices.txt"));

        ArgumentCaptor<String> titles = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> docTitles = ArgumentCaptor.forClass(String.class);
        verify(chunks.rag, times(4)).ingest(
                any(Tenant.class), titles.capture(), anyString(), eq("prices.txt"), keys.capture(), docTitles.capture(),
                any(KnowledgeChunkMeta.class));

        assertEquals("Price list (1)", titles.getAllValues().get(0));
        assertEquals("Price list (2)", titles.getAllValues().get(1));
        assertEquals("Price list (3)", titles.getAllValues().get(2));
        assertEquals("Price list", titles.getAllValues().get(3));
        assertEquals(2, new HashSet<String>(keys.getAllValues()).size());
        assertFalse(keys.getAllValues().get(0).equals(keys.getAllValues().get(3)));
        assertEquals(keys.getAllValues().get(0), keys.getAllValues().get(1));
        assertEquals(keys.getAllValues().get(0), keys.getAllValues().get(2));
        for (String docTitle : docTitles.getAllValues()) {
            assertEquals("Price list", docTitle);
        }
    }

    @Test
    void quotaFailureReturnsPaymentRequiredMessage() {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        ResponseEntity<Map<String, Object>> response = handler.quota(
                new KnowledgeQuotaException(KnowledgeQuota.UPGRADE_MESSAGE));
        assertEquals(HttpStatus.PAYMENT_REQUIRED, response.getStatusCode());
        assertEquals(KnowledgeQuota.UPGRADE_MESSAGE, response.getBody().get("message"));
    }

    private static Tenant tenant(long id, SubscriptionPlan plan, SubscriptionStatus status, boolean active) {
        Tenant tenant = new Tenant();
        tenant.setId(Long.valueOf(id));
        tenant.setActive(active);
        tenant.setSubscriptionPlan(plan);
        tenant.setSubscriptionStatus(status);
        return tenant;
    }

    private static final class Chunks {
        final Map<Long, Integer> counts = new HashMap<Long, Integer>();
        final RagService rag = mock(RagService.class);
        final KnowledgeIngestService service;

        Chunks() {
            KnowledgeChunkRepository repo = mock(KnowledgeChunkRepository.class);
            when(repo.countByTenantId(any(Long.class))).thenAnswer(invocation -> {
                Long id = (Long) invocation.getArgument(0);
                Integer stored = counts.get(id);
                return stored == null ? Long.valueOf(0L) : Long.valueOf(stored.longValue());
            });
            doAnswer(invocation -> {
                Tenant saved = (Tenant) invocation.getArgument(0);
                Integer stored = counts.get(saved.getId());
                counts.put(saved.getId(), Integer.valueOf(stored == null ? 1 : stored.intValue() + 1));
                return null;
            }).when(rag).ingest(any(Tenant.class), anyString(), anyString(), anyString(), anyString(), anyString(), any(KnowledgeChunkMeta.class));
            service = new KnowledgeIngestService(
                    rag,
                    repo,
                    new SubscriptionBillingService(null, null, null, null, null, null));
        }

        int count(long id) {
            Integer stored = counts.get(Long.valueOf(id));
            return stored == null ? 0 : stored.intValue();
        }
    }
}
