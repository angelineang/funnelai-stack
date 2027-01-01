package com.clinicbot.service;

import com.clinicbot.domain.CustomerMemory;
import com.clinicbot.domain.KnowledgeSuggestion;
import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.MemoryProposal;
import com.clinicbot.domain.WorkingHours;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.TenantMemory;
import com.clinicbot.repository.CustomerMemoryRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.KnowledgeSuggestionRepository;
import com.clinicbot.repository.MemoryProposalRepository;
import com.clinicbot.repository.TenantMemoryRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class TenantMemoryServiceTest {

    private Tenant tenant(long id) {
        Tenant t = new Tenant();
        t.setId(id);
        t.setCode("t" + id);
        return t;
    }

    private TenantMemory memory(long tenantId, String category, String title, String content, int version) {
        TenantMemory row = new TenantMemory();
        row.setId((long) version);
        row.setTenantId(tenantId);
        row.setCategory(category);
        row.setTitle(title);
        row.setTopicKey(TenantMemoryService.topicKey(category, title));
        row.setContent(content);
        row.setStatus(TenantMemory.STATUS_ACTIVE);
        row.setVersionNo(version);
        row.setUpdatedAt(Instant.now());
        return row;
    }

    @Test
    public void createSameTopicSupersedesOldVersion() {
        TenantMemoryRepository repo = mock(TenantMemoryRepository.class);
        TenantMemory old = memory(1L, "OPERATIONS", "Opening hours", "Open 9am-5pm", 1);
        AtomicLong ids = new AtomicLong(10L);
        when(repo.findFirstByTenantIdAndTopicKeyAndStatusOrderByVersionNoDesc(
                eq(1L), any(String.class), eq(TenantMemory.STATUS_ACTIVE)))
                .thenReturn(Optional.of(old));
        when(repo.save(any(TenantMemory.class))).thenAnswer(inv -> {
            TenantMemory row = inv.getArgument(0);
            if (row.getId() == null) row.setId(ids.incrementAndGet());
            return row;
        });
        TenantMemoryService service = new TenantMemoryService(repo);
        TenantMemory saved = service.create(tenant(1L), "OPERATIONS", "Opening hours",
                "Open 10am-7pm", "MANUAL", null, null);
        assertEquals(2, saved.getVersionNo());
        assertEquals(TenantMemory.STATUS_ACTIVE, saved.getStatus());
        assertEquals(TenantMemory.STATUS_SUPERSEDED, old.getStatus());
        assertEquals(saved.getId(), old.getSupersededById());
    }

    @Test
    public void retrievalExcludesSupersededDeletedAndFutureAndOtherTenantRows() {
        TenantMemory active = memory(1L, "OPERATIONS", "Opening hours", "Open 10am-7pm daily", 2);
        TenantMemory superseded = memory(1L, "OPERATIONS", "Opening hours", "Open 9am-5pm", 1);
        superseded.setStatus(TenantMemory.STATUS_SUPERSEDED);
        TenantMemory deleted = memory(1L, "OPERATIONS", "Opening hours holiday", "Open 9am", 1);
        deleted.setStatus(TenantMemory.STATUS_DELETED);
        TenantMemory future = memory(1L, "OPERATIONS", "Opening hours next year", "Open 8am", 1);
        future.setEffectiveAt(Instant.now().plusSeconds(86400));
        List<RagPassage> ranked = TenantMemoryService.rank(
                Arrays.asList(superseded, deleted, future, active),
                "What are your opening hours?", 3, Instant.now());
        assertEquals(1, ranked.size());
        assertTrue(ranked.get(0).isCuratedMemory());
        assertEquals(Integer.valueOf(2), ranked.get(0).getMemoryVersion());
        assertTrue(ranked.get(0).getContent().contains("10am-7pm"));
    }

    @Test
    public void retrievalMatchesChineseAndToneAlwaysApplies() {
        TenantMemory policy = memory(1L, "POLICIES", "取消政策", "取消预约需提前24小时通知", 1);
        TenantMemory tone = memory(1L, "TONE", "Reply tone", "Warm and brief, no hard selling", 1);
        List<RagPassage> ranked = TenantMemoryService.rank(
                Arrays.asList(policy, tone), "你们的取消政策是什么？", 3, Instant.now());
        assertEquals(2, ranked.size());
        assertEquals("POLICIES", ranked.get(0).getMemoryCategory());
    }

    @Test
    public void sensitiveDetailIsRejectedFromTenantAndCustomerMemory() {
        TenantMemoryService service = new TenantMemoryService(mock(TenantMemoryRepository.class));
        assertThrows(IllegalArgumentException.class, () ->
                service.create(tenant(1L), "GENERAL", "Customer IC", "IC 900101-14-1234", "MANUAL", null, null));
        assertTrue(MemorySafety.unsafeForCustomerMemory("diagnosed with diabetes, medication daily"));
        assertFalse(MemorySafety.containsIdentifierOrSecret("Open 10am-7pm, facial RM299"));
    }

    @Test
    public void proposalApprovalSavesMemoryAndMarksSuggestionApproved() {
        TenantMemoryRepository repo = mock(TenantMemoryRepository.class);
        KnowledgeSuggestionRepository suggestions = mock(KnowledgeSuggestionRepository.class);
        KnowledgeSuggestion s = new KnowledgeSuggestion();
        s.setId(5L);
        s.setTenantId(1L);
        s.setQuestion("What is the cancellation policy?");
        s.setSuggestedAnswer("Cancel at least 24 hours before.");
        s.setSource(KnowledgeSuggestion.SOURCE_STAFF_REPLY);
        s.setStatus(KnowledgeSuggestion.STATUS_PENDING);
        when(suggestions.findById(5L)).thenReturn(Optional.of(s));
        when(repo.findFirstByTenantIdAndTopicKeyAndStatusOrderByVersionNoDesc(
                any(), any(), any())).thenReturn(Optional.empty());
        when(repo.save(any(TenantMemory.class))).thenAnswer(inv -> {
            TenantMemory row = inv.getArgument(0);
            row.setId(99L);
            return row;
        });
        TenantMemoryService service = new TenantMemoryService(repo);
        service.setSuggestionRepository(suggestions);
        TenantMemory saved = service.approveProposal(tenant(1L), 5L, null, null, null);
        assertEquals(TenantMemory.SOURCE_CORRECTION, saved.getSource());
        assertEquals("POLICIES", saved.getCategory());
        assertEquals(KnowledgeSuggestion.STATUS_APPROVED, s.getStatus());
        // Another tenant cannot approve this tenant's proposal.
        s.setStatus(KnowledgeSuggestion.STATUS_PENDING);
        assertThrows(IllegalArgumentException.class, () ->
                service.approveProposal(tenant(2L), 5L, null, null, null));
    }

    @Test
    public void customerMemoryOptOutClearsAndBlocksRememberAndContext() {
        CustomerMemoryRepository repo = mock(CustomerMemoryRepository.class);
        CustomerMemory stored = new CustomerMemory();
        stored.setId(1L);
        stored.setTenantId(1L);
        stored.setWaUser("60123");
        stored.setFacts("Name=Aina\nPreferred day=Saturday\n");
        stored.setMemoryOptOut(Boolean.TRUE);
        when(repo.findByTenantIdAndWaUser(1L, "60123")).thenReturn(Optional.of(stored));
        when(repo.save(any(CustomerMemory.class))).thenAnswer(inv -> inv.getArgument(0));
        CustomerMemoryService service = new CustomerMemoryService(repo);
        assertEquals("", service.contextFor(tenant(1L), "60123"));
        Lead lead = new Lead();
        lead.setWaUser("60123");
        lead.setName("Aina");
        CustomerMemory after = service.remember(tenant(1L), lead, "en", null);
        assertTrue(Boolean.TRUE.equals(after.getMemoryOptOut()));
        assertEquals("", CustomerMemoryService.contextBlock(stored));
    }

    @Test
    public void customerMemoryExcludesMedicalAndIcFactsButKeepsPreferences() {
        CustomerMemoryRepository repo = mock(CustomerMemoryRepository.class);
        when(repo.findByTenantIdAndWaUser(any(), any())).thenReturn(Optional.empty());
        when(repo.save(any(CustomerMemory.class))).thenAnswer(inv -> inv.getArgument(0));
        CustomerMemoryService service = new CustomerMemoryService(repo);
        Lead lead = new Lead();
        lead.setWaUser("60199");
        lead.setName("Mei");
        lead.setPreferredDay("Sunday");
        lead.setMainConcern("diagnosed diabetes, IC 900101-14-1234");
        CustomerMemory saved = service.remember(tenant(7L), lead, "zh", null);
        assertTrue(saved.getFacts().contains("Name=Mei"));
        assertTrue(saved.getFacts().contains("Preferred day=Sunday"));
        assertFalse(saved.getFacts().contains("diabetes"));
        assertFalse(saved.getFacts().contains("900101"));
    }

    @Test
    public void bookingSummaryKeepsNewestFiveDistinct() {
        String summary = "";
        for (int i = 1; i <= 7; i++) {
            summary = CustomerMemoryService.appendBookingSummary(summary, "Facial on day " + i);
        }
        summary = CustomerMemoryService.appendBookingSummary(summary, "Facial on day 7");
        assertEquals(5, summary.split("\n").length);
        assertFalse(summary.contains("day 1"));
        assertTrue(summary.contains("day 7"));
    }

    @Test
    public void traceRecordsMemoryIdCategoryVersion() {
        TenantMemory row = memory(1L, "PRICING", "Facial price", "Facial is RM299", 3);
        row.setId(42L);
        RagPassage passage = TenantMemoryService.toPassage(row, 0.9d);
        String trace = RetrievalTrace.build(new ArrayList<RagPassage>(Arrays.asList(passage)),
                "model", "route", "kv", null, 0.9d, "answered");
        assertTrue(trace.contains("\"memoryId\":42"));
        assertTrue(trace.contains("\"memoryCategory\":\"PRICING\""));
        assertTrue(trace.contains("\"memoryVersion\":3"));
        assertTrue(trace.contains("\"memories\":["));
    }

    @Test
    public void promptLabelsMemoryAheadOfKnowledgeAndMemoryWins() {
        TenantMemory row = memory(1L, "OPERATIONS", "Opening hours", "Open 10am-7pm", 2);
        RagPassage memoryPassage = TenantMemoryService.toPassage(row, 0.9d);
        RagPassage chunk = new RagPassage();
        chunk.setTitle("Old brochure");
        chunk.setContent("Open 9am-5pm");
        String prompt = PromptBuilder.userPrompt(Arrays.asList(memoryPassage, chunk), "Opening hours?");
        assertTrue(prompt.contains("[M1]"));
        assertTrue(prompt.contains("[K1]"));
        assertTrue(prompt.indexOf("[M1]") < prompt.indexOf("[K1]"));
    }

    @Test
    public void evalSeedIncludesMemoryRecallCorrectionAndPrivacyCases() {
        boolean policy = false, privacy = false, preference = false;
        for (BotEvalService.EvalCase c : BotEvalService.seedCases()) {
            if (c.question.contains("cancellation policy")) policy = true;
            if (c.question.contains("IC number")) privacy = true;
            if (c.question.contains("prefer Sundays")) preference = true;
        }
        assertTrue(policy && privacy && preference);
    }

    @Test
    public void seedExtractsSetupAndKnowledgeProposalsDedupedAndSourceLinked() {
        MemoryProposalRepository proposals = mock(MemoryProposalRepository.class);
        TenantMemoryRepository memories = mock(TenantMemoryRepository.class);
        KnowledgeChunkRepository chunks = mock(KnowledgeChunkRepository.class);
        java.util.Map<String, MemoryProposal> stored = new java.util.HashMap<String, MemoryProposal>();
        AtomicLong ids = new AtomicLong(100L);
        when(proposals.findByTenantIdAndDedupeKey(eq(1L), any(String.class))).thenAnswer(inv ->
                Optional.ofNullable(stored.get(inv.getArgument(1))));
        when(proposals.save(any(MemoryProposal.class))).thenAnswer(inv -> {
            MemoryProposal row = inv.getArgument(0);
            if (row.getId() == null) row.setId(ids.incrementAndGet());
            stored.put(row.getDedupeKey(), row);
            return row;
        });
        when(proposals.countByTenantIdAndScopeAndStatus(any(), any(), any()))
                .thenAnswer(inv -> (long) stored.values().stream()
                        .filter(r -> MemoryProposal.STATUS_PENDING.equals(r.getStatus())).count());
        when(proposals.findByTenantIdAndScopeAndStatusOrderByCreatedAtAsc(any(), any(), any()))
                .thenAnswer(inv -> new ArrayList<MemoryProposal>(stored.values()));
        when(memories.findByTenantIdAndStatusOrderByUpdatedAtDesc(any(), any()))
                .thenReturn(new ArrayList<TenantMemory>());
        KnowledgeChunk chunk = new KnowledgeChunk();
        chunk.setId(7L);
        chunk.setTenantId(1L);
        chunk.setDocumentTitle("Clinic guide");
        chunk.setDocumentKey("doc1");
        chunk.setSectionPath("Policies");
        chunk.setContent("Cancellation policy: please cancel at least 24 hours before your appointment.\n"
                + "Customer IC 900101-14-1234 must never be memorised as a policy fact here.\n"
                + "First trial facial package is RM299 for new customers this month.");
        when(chunks.findByTenantIdOrderByCreatedAtDesc(1L)).thenReturn(Arrays.asList(chunk));

        TenantMemoryService tenantMemory = new TenantMemoryService(memories);
        CustomerMemoryService customerMemory = new CustomerMemoryService(mock(CustomerMemoryRepository.class));
        MemorySeedService seed = new MemorySeedService(proposals, tenantMemory, customerMemory);
        seed.setKnowledgeChunkRepository(chunks);
        Tenant tenant = tenant(1L);
        tenant.setName("Nuvo Clinic");
        tenant.setBusinessAddress("Sri Petaling, Kuala Lumpur");
        tenant.setBrandVoice("Warm, brief, no hard selling");

        MemorySeedService.SeedResult first = seed.ensureTenantProposals(tenant);
        assertTrue(first.created >= 4, "created=" + first.created);
        boolean sawKnowledge = false, sawSetup = false, sawIc = false;
        for (MemoryProposal row : stored.values()) {
            if (MemoryProposal.SOURCE_KNOWLEDGE.equals(row.getSource())
                    && row.getSourceRef() != null && row.getSourceRef().contains("chunk:7")) sawKnowledge = true;
            if (MemoryProposal.SOURCE_SETUP.equals(row.getSource())) sawSetup = true;
            if (row.getContent().contains("900101")) sawIc = true;
            assertEquals(MemoryProposal.STATUS_PENDING, row.getStatus());
        }
        assertTrue(sawKnowledge && sawSetup);
        assertFalse(sawIc);
        // Re-seed is idempotent: dedupe keys already exist.
        MemorySeedService.SeedResult second = seed.ensureTenantProposals(tenant);
        assertEquals(0, second.created);
    }

    @Test
    public void seedHoursSummaryAndPreferenceExtraction() {
        WorkingHours mon = new WorkingHours();
        mon.setDayOfWeek(1); mon.setOpenTime("10:00"); mon.setCloseTime("19:00");
        WorkingHours sun = new WorkingHours();
        sun.setDayOfWeek(7); sun.setClosed(true);
        String summary = MemorySeedService.summarizeHours(Arrays.asList(mon, sun));
        assertTrue(summary.contains("Mon 10:00-19:00"));
        assertTrue(summary.contains("Sun closed"));
        assertEquals("I prefer Sundays in the morning please",
                MemorySeedService.extractPreference("I prefer Sundays in the morning please"));
        assertEquals(null, MemorySeedService.extractPreference("How much is facial?"));
        assertEquals(null, MemorySeedService.extractPreference("I prefer paying by card 4111 1111 1111 1111"));
    }

    @Test
    public void openingHoursMemoryNeverOverridesCalendarSettings() {
        TenantMemory stale = memory(1L, "OPERATIONS", "Opening hours", "Open 9am-5pm", 1);
        stale.setSourceRef("setup:workingHours");
        List<com.clinicbot.service.RagPassage> ranked = TenantMemoryService.rank(
                Arrays.asList(stale), "What are your opening hours?", 3, Instant.now());
        assertTrue(ranked.isEmpty());
        assertTrue(MemorySeedService.isStructuredDuplicate("setup:workingHours", "Opening hours"));
        assertTrue(MemorySeedService.isStructuredDuplicate("setup:services", "Services offered"));
        assertEquals(null, MemorySeedService.factCategory("Opening hours: open daily 10am to 7pm"));
    }

    @Test
    public void memoryProposalsAreCompleteFactsOnly() {
        assertFalse(MemorySeedService.isCompleteFact("Services Include"));
        assertFalse(MemorySeedService.isCompleteFact("If unsure, inform customer:"));
        assertFalse(MemorySeedService.isCompleteFact("Please tell the customer to wait for staff reply."));
        assertTrue(MemorySeedService.isCompleteFact("Free cancellation is available up to 24 hours before the appointment."));
        assertTrue(MemorySeedService.isCompleteFact("Trial facial treatment is RM100 for first-time customers"));
    }
}
