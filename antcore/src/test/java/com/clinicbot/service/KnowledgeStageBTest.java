package com.clinicbot.service;

import com.clinicbot.controller.ConversationController;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.KnowledgeTombstone;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.KnowledgeDocumentRepository;
import com.clinicbot.repository.KnowledgeTombstoneRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.QaCacheEntryRepository;
import com.clinicbot.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import javax.persistence.Column;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Stage B: conflict handling beyond prices, tombstone + delete verification,
 * atomic replace swap, and the context token-budget allocator.
 */
class KnowledgeStageBTest {

    private Tenant tenant() {
        Tenant tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        tenant.setName("Nuvo");
        tenant.setKnowledgePlan("VIP");
        return tenant;
    }

    private KnowledgeChunk chunk(long id, String title, String content, String key,
                                 int version, Instant effectiveAt) {
        KnowledgeChunk chunk = new KnowledgeChunk();
        chunk.setId(id);
        chunk.setTenantId(7L);
        chunk.setTitle(title);
        chunk.setDocumentTitle(title);
        chunk.setContent(content);
        chunk.setSource("manual");
        chunk.setDocumentKey(key);
        chunk.setVersion(Integer.valueOf(version));
        chunk.setEffectiveAt(effectiveAt);
        chunk.setCreatedAt(effectiveAt);
        return chunk;
    }

    private RagPassage passage(String title, String content, Instant effectiveAt, double cosine) {
        RagPassage passage = new RagPassage();
        passage.setTitle(title);
        passage.setContent(content);
        passage.setEffectiveAt(effectiveAt);
        passage.setUploadedAt(effectiveAt);
        passage.setCosine(cosine);
        return passage;
    }

    // ------------------------------------------------------------------
    // Conflict detection
    // ------------------------------------------------------------------

    @Test
    void hoursConflictDetectedWithOldAndNewValues() {
        Instant oldAt = Instant.parse("2026-12-01T00:00:00Z");
        Instant newAt = Instant.parse("2026-12-30T00:00:00Z");
        KnowledgeConflictDetector.View older = KnowledgeConflictDetector.ofChunk(
                chunk(1L, "Opening Hours", "Opening Hours\nWe are open 9am-5pm every day.", "k1", 1, oldAt));
        KnowledgeConflictDetector.View newer = KnowledgeConflictDetector.ofChunk(
                chunk(2L, "Business Hours", "Business Hours\nWe are open 10am-7pm every day.", "k2", 1, newAt));
        List<KnowledgeConflictDetector.Conflict> conflicts =
                KnowledgeConflictDetector.conflictsBetween(older, newer);
        assertEquals(1, conflicts.size());
        assertEquals("TIME_RANGE", conflicts.get(0).kind);
        assertEquals("09:00-17:00", conflicts.get(0).oldValue);
        assertEquals("10:00-19:00", conflicts.get(0).newValue);
        assertTrue(conflicts.get(0).describe().contains("09:00-17:00"));
        assertTrue(conflicts.get(0).describe().contains("10:00-19:00"));
    }

    @Test
    void policyDateNumberAndPriceConflictsDetected() {
        Instant oldAt = Instant.parse("2026-12-01T00:00:00Z");
        Instant newAt = Instant.parse("2026-12-30T00:00:00Z");
        assertConflict("Refund Policy", "Refund Policy\nNo refund after treatment.",
                "Refund Policy", "Refund Policy\nFull refund within 7 days.", oldAt, newAt, "POLICY_REFUND");
        assertConflict("Promo Dates", "Promo Dates\nValid until 31 Dec 2026.",
                "Promo Dates", "Promo Dates\nValid until 31 Jan 2027.", oldAt, newAt, "DATE");
        assertConflict("Cancellation Policy", "Cancellation Policy\nCancel at least 2 days before.",
                "Cancellation Policy", "Cancellation Policy\nCancel at least 1 day before.",
                oldAt, newAt, "NUMBER_UNIT");
        assertConflict("Facial Price", "Facial Price\nHydra Facial RM199.",
                "Facial Price", "Facial Price\nHydra Facial RM219.", oldAt, newAt, "PRICE");
        assertConflict("Deposit Policy", "Deposit Policy\nNo deposit required to book.",
                "Deposit Policy", "Deposit Policy\nDeposit required to book.",
                oldAt, newAt, "POLICY_DEPOSIT");
    }

    private void assertConflict(String oldTitle, String oldText, String newTitle, String newText,
                                Instant oldAt, Instant newAt, String kind) {
        List<KnowledgeConflictDetector.Conflict> conflicts = KnowledgeConflictDetector.conflictsBetween(
                KnowledgeConflictDetector.ofChunk(chunk(1L, oldTitle, oldText, "k1", 1, oldAt)),
                KnowledgeConflictDetector.ofChunk(chunk(2L, newTitle, newText, "k2", 2, newAt)));
        boolean found = false;
        for (KnowledgeConflictDetector.Conflict conflict : conflicts) {
            if (kind.equals(conflict.kind)) {
                found = true;
            }
        }
        assertTrue(found, kind + " not detected in " + conflicts.size() + " conflicts");
    }

    @Test
    void differentTopicsAndAddedDetailAreNotConflicts() {
        Instant oldAt = Instant.parse("2026-12-01T00:00:00Z");
        Instant newAt = Instant.parse("2026-12-30T00:00:00Z");
        // Different topics with different hours: both can be true.
        assertTrue(KnowledgeConflictDetector.conflictsBetween(
                KnowledgeConflictDetector.ofChunk(chunk(1L, "Clinic Hours",
                        "Clinic Hours\nOpen 9am-5pm.", "k1", 1, oldAt)),
                KnowledgeConflictDetector.ofChunk(chunk(2L, "Pharmacy Counter",
                        "Pharmacy Counter\nOpen 10am-7pm.", "k2", 1, newAt))).isEmpty());
        // New version only adds a second time range: more detail, not a conflict.
        assertTrue(KnowledgeConflictDetector.conflictsBetween(
                KnowledgeConflictDetector.ofChunk(chunk(1L, "Opening Hours",
                        "Opening Hours\nWeekdays 9am-5pm.", "k1", 1, oldAt)),
                KnowledgeConflictDetector.ofChunk(chunk(2L, "Opening Hours",
                        "Opening Hours\nWeekdays 9am-5pm. Weekends 10am-2pm.", "k2", 2, newAt))).isEmpty());
        // Identical facts: no conflict.
        assertTrue(KnowledgeConflictDetector.conflictsBetween(
                KnowledgeConflictDetector.ofChunk(chunk(1L, "Opening Hours",
                        "Opening Hours\nOpen 9am-5pm.", "k1", 1, oldAt)),
                KnowledgeConflictDetector.ofChunk(chunk(2L, "Opening Hours",
                        "Opening Hours\nOpen 09:00-17:00 daily.", "k2", 2, newAt))).isEmpty());
    }

    @Test
    void retrievalDropsOlderConflictingPassageAndKeepsNewest() {
        Instant oldAt = Instant.parse("2026-12-01T00:00:00Z");
        Instant newAt = Instant.parse("2026-12-30T00:00:00Z");
        RagPassage older = passage("Opening Hours", "Opening Hours\nOpen 9am-5pm.", oldAt, 0.9d);
        RagPassage newer = passage("Opening Hours", "Opening Hours\nOpen 10am-7pm.", newAt, 0.8d);
        KnowledgeConflictDetector.FilterResult result = KnowledgeConflictDetector
                .filterPassages(Arrays.asList(older, newer));
        assertEquals(1, result.kept.size());
        assertTrue(result.kept.get(0) == newer);
        assertEquals(1, result.dropped.size());
        assertFalse(result.conflicts.isEmpty());
    }

    @Test
    void equalAgeConflictKeepsBothAndSupersededAlwaysDropped() {
        Instant at = Instant.parse("2026-12-30T00:00:00Z");
        RagPassage a = passage("Opening Hours", "Opening Hours\nOpen 9am-5pm.", at, 0.9d);
        RagPassage b = passage("Opening Hours", "Opening Hours\nOpen 10am-7pm.", at, 0.8d);
        assertEquals(2, KnowledgeConflictDetector.filterPassages(Arrays.asList(a, b)).kept.size());
        b.setSuperseded(true);
        KnowledgeConflictDetector.FilterResult result =
                KnowledgeConflictDetector.filterPassages(Arrays.asList(a, b));
        assertEquals(1, result.kept.size());
        assertTrue(result.kept.get(0) == a);
        // Empty and single-passage inputs stay untouched.
        assertEquals(0, KnowledgeConflictDetector
                .filterPassages(new ArrayList<RagPassage>()).kept.size());
        assertEquals(1, KnowledgeConflictDetector
                .filterPassages(Collections.singletonList(a)).kept.size());
    }

    @Test
    void ingestMarksOlderConflictingChunkSupersededAndWarnsStaff() {
        Instant oldAt = Instant.parse("2026-12-01T00:00:00Z");
        KnowledgeChunk old = chunk(11L, "Opening Hours",
                "Opening Hours\nWe are open 9am-5pm every day.", "old-key", 1, oldAt);
        RagService rag = mock(RagService.class);
        KnowledgeChunkRepository repo = mock(KnowledgeChunkRepository.class);
        when(repo.findByTenantIdAndDocumentHash(eq(7L), anyString()))
                .thenReturn(new ArrayList<KnowledgeChunk>());
        when(repo.findByTenantIdAndSourceAndDocumentTitle(eq(7L), anyString(), anyString()))
                .thenReturn(new ArrayList<KnowledgeChunk>());
        when(repo.findByTenantIdOrderByCreatedAtDesc(7L))
                .thenReturn(Collections.singletonList(old));
        when(repo.countByTenantId(7L)).thenReturn(1L);
        KnowledgeIngestService service = new KnowledgeIngestService(
                rag, repo, mock(SubscriptionBillingService.class));
        KnowledgeIngestService.IngestResult result = service.ingestTextResult(
                tenant(), "Opening Hours", "We are open 10am-7pm every day.", "manual", null, null);
        assertEquals(1, result.getChunks());
        assertEquals(1, result.getSupersededChunks());
        assertFalse(result.getConflicts().isEmpty());
        assertEquals("09:00-17:00", result.getConflicts().get(0).get("oldValue"));
        assertEquals("10:00-19:00", result.getConflicts().get(0).get("newValue"));
        assertTrue(result.getWarning().contains("Conflict check"));
        assertNotNull(old.getSupersededAt());
        assertNotNull(old.getSupersededBy());
        verify(repo).save(old);
    }

    // ------------------------------------------------------------------
    // Tombstone + atomic replace + delete verification
    // ------------------------------------------------------------------

    @Test
    void replaceWritesNewVersionBeforeDeletingOldAndLeavesTombstone() {
        Instant oldAt = Instant.parse("2026-12-01T00:00:00Z");
        KnowledgeChunk old = chunk(11L, "Price List", "Price List\nFacial RM199.", "old-key", 1, oldAt);
        old.setSource("prices.txt");
        old.setDocumentHash(repeat("a", 64));
        RagService rag = mock(RagService.class);
        KnowledgeChunkRepository repo = mock(KnowledgeChunkRepository.class);
        KnowledgeTombstoneRepository tombstones = mock(KnowledgeTombstoneRepository.class);
        when(repo.findByTenantIdAndDocumentHash(eq(7L), anyString()))
                .thenReturn(new ArrayList<KnowledgeChunk>());
        when(repo.findByTenantIdAndSourceAndDocumentTitle(eq(7L), eq("prices.txt"), eq("Price List")))
                .thenReturn(Collections.singletonList(old));
        when(repo.findByTenantIdOrderByCreatedAtDesc(7L))
                .thenReturn(Collections.singletonList(old));
        when(repo.countByTenantId(7L)).thenReturn(1L);
        KnowledgeIngestService service = new KnowledgeIngestService(
                rag, repo, mock(SubscriptionBillingService.class));
        service.setKnowledgeTombstoneRepository(tombstones);
        KnowledgeIngestService.IngestResult result = service.ingestTextResult(
                tenant(), "Price List", "Facial RM219.", "prices.txt", "new-key", null);
        assertEquals(2, result.getVersion());
        assertEquals(1, result.getReplacedChunks());
        // Staging first, then delete: the swap order inside the transaction.
        InOrder order = inOrder(rag, repo);
        order.verify(rag).ingest(any(Tenant.class), anyString(), anyString(), anyString(),
                anyString(), anyString(), any(KnowledgeChunkMeta.class));
        order.verify(repo).deleteAll(anyList());
        // Tombstone carries tenant/key/hash/version/reason/actor/replacement.
        org.mockito.ArgumentCaptor<List> captor = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(tombstones).saveAll(captor.capture());
        KnowledgeTombstone stone = (KnowledgeTombstone) captor.getValue().get(0);
        assertEquals(Long.valueOf(7L), stone.getTenantId());
        assertEquals("old-key", stone.getDocumentKey());
        assertEquals(repeat("a", 64), stone.getDocumentHash());
        assertEquals(Integer.valueOf(1), stone.getVersion());
        assertEquals(KnowledgeTombstone.REPLACED, stone.getReason());
        assertEquals("new-key", stone.getSupersededByKey());
        assertNotNull(stone.getDeletedAt());
        assertNotNull(stone.getActor());
    }

    @Test
    void deleteLeavesTombstoneClearsCacheAndVerifiesZeroRemaining() {
        Tenant tenant = tenant();
        Instant at = Instant.parse("2026-12-01T00:00:00Z");
        KnowledgeChunk old = chunk(11L, "Opening Hours",
                "Opening Hours\nOpen 9am-5pm.", "doc-key", 3, at);
        PortalAuthService auth = mock(PortalAuthService.class);
        when(auth.requireTenant(anyString(), eq("nuvo"))).thenReturn(tenant);
        KnowledgeChunkRepository chunks = mock(KnowledgeChunkRepository.class);
        when(chunks.findByTenantIdAndDocumentKey(7L, "doc-key"))
                .thenReturn(Collections.singletonList(old));
        when(chunks.countByTenantIdAndDocumentKey(7L, "doc-key")).thenReturn(0L);
        KnowledgeDocumentRepository docs = mock(KnowledgeDocumentRepository.class);
        when(docs.findByTenantIdAndDocumentKey(7L, "doc-key"))
                .thenReturn(new ArrayList<com.clinicbot.domain.KnowledgeDocument>());
        QaCacheEntryRepository cache = mock(QaCacheEntryRepository.class);
        when(cache.deleteByTenant(7L)).thenReturn(4);
        KnowledgeTombstoneRepository tombstones = mock(KnowledgeTombstoneRepository.class);
        ConversationController controller = new ConversationController(
                mock(ConversationService.class), mock(LeadRepository.class),
                mock(BookingRequestRepository.class), mock(PromotionRepository.class),
                chunks, docs, cache, mock(SubscriptionBillingService.class), auth,
                mock(WhatsAppInboundService.class), mock(KnowledgeFileStore.class),
                mock(TelemetryService.class), mock(FacebookMessengerService.class));
        controller.setKnowledgeTombstoneRepository(tombstones);
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("ids", Collections.singletonList("doc-key"));
        Map<String, Object> out = controller.deleteKnowledgeSelection("Bearer x", "nuvo", body);
        assertEquals("deleted", out.get("status"));
        assertEquals(Boolean.TRUE, out.get("verifiedRemoved"));
        assertEquals(Long.valueOf(0L), out.get("remainingChunks"));
        assertEquals(4, out.get("cacheCleared"));
        verify(chunks).deleteAll(anyList());
        verify(cache).deleteByTenant(7L);
        org.mockito.ArgumentCaptor<List> captor = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(tombstones).saveAll(captor.capture());
        KnowledgeTombstone stone = (KnowledgeTombstone) captor.getValue().get(0);
        assertEquals(KnowledgeTombstone.DELETED, stone.getReason());
        assertEquals(Integer.valueOf(3), stone.getVersion());
        assertEquals(Integer.valueOf(1), stone.getChunksRemoved());
    }

    @Test
    void supersededChunksNeverWinPriceQuote() {
        Instant at = Instant.parse("2026-12-01T00:00:00Z");
        KnowledgeChunk old = chunk(11L, "Prices", "Hydra Facial RM199", "k1", 1, at);
        old.setSupersededAt(Instant.parse("2026-12-30T00:00:00Z"));
        assertNull(MenuPriceQuote.reply("how much is hydra facial", null,
                Collections.singletonList(old)));
        assertTrue(LatestPricePicker.currentOnly(Collections.singletonList(old)).isEmpty());
    }

    @Test
    void newColumnsAreNullableForOldDatabase() throws Exception {
        assertNullable(KnowledgeChunk.class, "supersededAt");
        assertNullable(KnowledgeChunk.class, "supersededBy");
        assertNullable(ChatLog.class, "contextBudget");
        assertNullable(KnowledgeTombstone.class, "documentKey");
        assertNullable(KnowledgeTombstone.class, "documentHash");
        assertNullable(KnowledgeTombstone.class, "version");
        assertNullable(KnowledgeTombstone.class, "actor");
    }

    private void assertNullable(Class<?> type, String field) throws Exception {
        Field f = type.getDeclaredField(field);
        Column column = f.getAnnotation(Column.class);
        assertNotNull(column, field);
        assertTrue(column.nullable(), field + " must stay nullable for old rows");
    }

    // ------------------------------------------------------------------
    // Context budget allocator
    // ------------------------------------------------------------------

    @Test
    void normalPromptPacksUnchanged() {
        RagPassage a = passage("Hours", "Open 9am-5pm.", Instant.now(), 0.9d);
        RagPassage b = passage("Prices", "Facial RM199.", Instant.now(), 0.8d);
        ContextBudgetAllocator.Plan plan = ContextBudgetAllocator.pack(
                "system rules", "booking rules", Arrays.asList(a, b), "what time open?",
                8000, 700, 2000, 3000);
        assertEquals(2, plan.passages.size());
        assertEquals(0, plan.droppedPassages);
        assertFalse(plan.rulesTrimmed);
        assertEquals("booking rules", plan.rulesText);
        assertTrue(plan.summary().contains("evidence="));
    }

    @Test
    void longHistoryIsCappedAndNeverCrowdsEvidence() {
        StringBuilder history = new StringBuilder("RULE: never confirm a booking.\n");
        for (int i = 0; i < 400; i++) {
            history.append("Customer said something long ago number ").append(i).append(".\n");
        }
        history.append("Latest: customer prefers Saturday morning.");
        RagPassage evidence = passage("Hours", "Open 10am-7pm every day.", Instant.now(), 0.9d);
        ContextBudgetAllocator.Plan plan = ContextBudgetAllocator.pack(
                "system", history.toString(), Collections.singletonList(evidence), "open?",
                1200, 300, 400, 600);
        assertEquals(1, plan.passages.size());
        assertTrue(plan.rulesTrimmed);
        assertTrue(plan.rulesText.contains("never confirm a booking"));
        assertTrue(plan.rulesText.contains("Saturday morning"));
        assertTrue(plan.rulesTokens <= 400);
        assertTrue(plan.estimatedPromptTokens() + plan.answerReserve <= 1200 + plan.evidenceTokens);
    }

    @Test
    void evidencePacksByScoreUntilBudgetAndBestAlwaysKept() {
        String big = repeat("evidence words here ", 60);
        RagPassage weak = passage("Weak", big, Instant.now(), 0.2d);
        RagPassage strong = passage("Strong", big, Instant.now(), 0.95d);
        RagPassage keyword = passage("Promo", "Promo RM99.", Instant.now(), 0.0d);
        keyword.setKeyword(true);
        ContextBudgetAllocator.Plan plan = ContextBudgetAllocator.pack(
                "system", "", Arrays.asList(weak, strong, keyword), "price?",
                900, 200, 200, 500);
        assertTrue(plan.passages.contains(keyword));
        assertTrue(plan.passages.contains(strong));
        assertFalse(plan.passages.contains(weak));
        assertEquals(1, plan.droppedPassages);
        // Even a tiny budget keeps the single best passage.
        ContextBudgetAllocator.Plan tiny = ContextBudgetAllocator.pack(
                "system", "", Collections.singletonList(strong), "price?",
                100, 50, 10, 10);
        assertEquals(1, tiny.passages.size());
        // Disabled budget keeps everything, still measured.
        ContextBudgetAllocator.Plan off = ContextBudgetAllocator.pack(
                "system", "rules", Arrays.asList(weak, strong), "price?", 0, 0, 0, 0);
        assertEquals(2, off.passages.size());
        assertTrue(off.evidenceTokens > 0);
    }

    @Test
    void tokenEstimateCountsCjkAndBudgetAggregatesInUsage() {
        assertTrue(ContextBudgetAllocator.estimateTokens("营业时间几点开门")
                > ContextBudgetAllocator.estimateTokens("open?"));
        ChatLog row = new ChatLog();
        row.setTenantId(7L);
        row.setWaUser("60123456789");
        row.setQuestion("open?");
        row.setAnswer("10am-7pm");
        row.setTokensUsed(500);
        row.setCreatedAt(LocalDate.now(TokenUsageService.KL).atStartOfDay(TokenUsageService.KL).toInstant());
        row.setContextBudget("budget=8000;system=900;rules=300;evidence=450;question=20;"
                + "answerReserve=700;packed=3;dropped=1;rulesTrimmed=0");
        Map<String, Object> usage = TokenUsageService.summarize(
                Collections.singletonList(row), LocalDate.now(TokenUsageService.KL), 7,
                new AppProperties.TokenUsage());
        @SuppressWarnings("unchecked")
        Map<String, Object> budget = (Map<String, Object>) usage.get("contextBudget");
        assertNotNull(budget);
        assertEquals(1, budget.get("replies"));
        assertEquals(450L, budget.get("avgEvidenceTokens"));
        assertEquals(1L, budget.get("droppedPassages"));
    }

    private static String repeat(String text, int times) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < times; i++) {
            sb.append(text);
        }
        return sb.toString();
    }
}
