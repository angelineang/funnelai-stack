package com.clinicbot.service;

import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.KnowledgeDocument;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.PgVectorSql;
import com.clinicbot.service.impl.RagServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import javax.persistence.Column;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Stage A: ingest dedupe/replace, chunk metadata, heading-aware chunking, branch pre-filter. */
class KnowledgeStageATest {

    private Tenant tenant() {
        Tenant tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        tenant.setName("Nuvo");
        tenant.setKnowledgePlan("VIP");
        return tenant;
    }

    private KnowledgeIngestService service(RagService rag, KnowledgeChunkRepository repo) {
        return new KnowledgeIngestService(rag, repo, mock(SubscriptionBillingService.class));
    }

    @Test
    void hashIgnoresLineEndingsAndTrailingSpacesButNotPriceChanges() {
        String a = KnowledgeContentHash.sha256("Facial - RM199\r\nBotox - RM200  \r\n");
        String b = KnowledgeContentHash.sha256("Facial - RM199\nBotox - RM200");
        assertEquals(a, b);
        assertEquals(64, a.length());
        assertNotEquals(a, KnowledgeContentHash.sha256("Facial - RM219\nBotox - RM200"));
    }

    @Test
    void chunksCarryDocumentTitleAndHeadingPath() {
        StringBuilder filler = new StringBuilder();
        while (filler.length() < 500) {
            filler.append("General notes about the clinic and its treatments for new customers. ");
        }
        String doc = "# Price List\n\n" + filler + "\n\n## Facial\n\n"
                + "Hydra Facial is RM199 for first trial.\n\n"
                + "## Body\n\nSlimming wrap is RM299 per session.";
        List<HeadingChunker.Part> parts = HeadingChunker.chunk("Prices 2026", doc);
        assertFalse(parts.isEmpty());
        boolean sawFacial = false;
        for (HeadingChunker.Part part : parts) {
            assertTrue(part.getText().startsWith("Prices 2026"), part.getText());
            if (part.getText().contains("Hydra Facial")) {
                sawFacial = true;
                assertTrue(part.getText().contains("Price List > Facial"), part.getText());
                assertEquals("Price List > Facial", part.getSectionPath());
            }
        }
        assertTrue(sawFacial);
    }

    @Test
    void faqQuestionStaysWithItsAnswer() {
        StringBuilder doc = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            doc.append("Q: Question number ").append(i).append(" about booking?\n");
            doc.append("A: Answer number ").append(i)
                    .append(" explains the booking rule in enough detail for staff and customers alike,")
                    .append(" including the deposit, rescheduling window and what to bring along.\n\n");
        }
        List<HeadingChunker.Part> parts = HeadingChunker.chunk("FAQ", doc.toString());
        assertTrue(parts.size() > 1);
        for (HeadingChunker.Part part : parts) {
            for (int i = 0; i < 12; i++) {
                if (part.getText().contains("Q: Question number " + i + " ")) {
                    assertTrue(part.getText().contains("A: Answer number " + i),
                            "Q" + i + " split from its answer: " + part.getText());
                }
            }
        }
    }

    @Test
    void priceRowsStayWholeWithTreatmentNameAndHeader() {
        StringBuilder doc = new StringBuilder("Treatment | Price\n");
        for (int i = 0; i < 60; i++) {
            doc.append("Treatment Number ").append(i).append(" Facial | RM").append(100 + i).append('\n');
        }
        List<HeadingChunker.Part> parts = HeadingChunker.chunk("Menu", doc.toString());
        assertTrue(parts.size() > 1);
        for (HeadingChunker.Part part : parts) {
            String[] lines = part.getText().split("\n");
            for (String line : lines) {
                if (line.contains("Treatment Number")) {
                    assertTrue(line.contains("| RM"), "price row split: " + line);
                }
            }
        }
        assertTrue(parts.get(1).getText().contains("Treatment | Price"),
                "table header repeated after split");
    }

    @Test
    void nextChunkRepeatsLastSentenceAsOverlap() {
        String sentence = "The trial facial costs RM199 and must be booked ahead.";
        StringBuilder doc = new StringBuilder();
        while (doc.length() < 1500) {
            doc.append("General clinic information that fills the first section of this note. ");
        }
        doc.append(sentence).append("\n\n");
        while (doc.length() < 3400) {
            doc.append("More general information follows in the second section of the note. ");
        }
        List<HeadingChunker.Part> parts = HeadingChunker.chunk("Notes", doc.toString());
        assertTrue(parts.size() >= 2);
        assertTrue(parts.get(0).getText().contains(sentence));
        assertTrue(parts.get(1).getText().contains(sentence),
                "one-sentence overlap missing: " + parts.get(1).getText());
        for (HeadingChunker.Part part : parts) {
            assertTrue(part.getText().length() <= HeadingChunker.PART_CHARS + 300,
                    "chunk over cap: " + part.getText().length());
        }
    }

    @Test
    void largePdfSizedDocumentChunksBeyondOldFortyPartCap() {
        // A 271KB PDF extracts to well over the old 40-part (~72k char) cap
        // and used to fail as "too long". ~300k chars must chunk cleanly.
        StringBuilder doc = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            doc.append("## Section ").append(i).append("\n\n");
            doc.append("Treatment details for section ").append(i)
                    .append(" explain pricing, booking rules, aftercare and who it suits,")
                    .append(" in enough detail for customers asking the bot about it. ")
                    .append("Staff should confirm suitability during consultation before booking.\n\n");
        }
        assertTrue(doc.length() > 72_000, "fixture must exceed old cap: " + doc.length());
        List<HeadingChunker.Part> parts = HeadingChunker.chunk("ant core.pdf", doc.toString());
        assertTrue(parts.size() > 40, "expected >40 parts, got " + parts.size());
        assertTrue(parts.size() <= HeadingChunker.MAX_PARTS);
        for (HeadingChunker.Part part : parts) {
            assertTrue(part.getText().length() <= HeadingChunker.PART_CHARS + 300,
                    "chunk over cap: " + part.getText().length());
        }
        assertTrue(parts.get(parts.size() - 1).getText().contains("Section 399")
                || parts.stream().anyMatch(p -> p.getText().contains("section 399")));
    }

    @Test
    void identicalReuploadIsSkippedWithWarning() {
        RagService rag = mock(RagService.class);
        KnowledgeChunkRepository repo = mock(KnowledgeChunkRepository.class);
        KnowledgeChunk existing = new KnowledgeChunk();
        existing.setId(11L);
        existing.setVersion(Integer.valueOf(2));
        when(repo.findByTenantIdAndDocumentHash(eq(7L), anyString()))
                .thenReturn(Collections.singletonList(existing));
        KnowledgeIngestService.IngestResult result = service(rag, repo)
                .ingestTextResult(tenant(), "Prices", "Facial - RM199", "prices.txt", null, null);
        assertTrue(result.isDuplicate());
        assertEquals(0, result.getChunks());
        assertEquals(2, result.getVersion());
        assertTrue(result.getWarning().contains("already stored"));
        verify(rag, never()).ingest(any(), anyString(), anyString(), anyString(),
                anyString(), anyString(), any());
        verify(repo, never()).deleteAll(anyList());
    }

    @Test
    void changedFileReuploadReplacesOldVersionAndBumpsVersion() {
        RagService rag = mock(RagService.class);
        KnowledgeChunkRepository repo = mock(KnowledgeChunkRepository.class);
        KnowledgeChunk old1 = new KnowledgeChunk();
        old1.setId(21L);
        old1.setDocumentKey("old-key");
        old1.setVersion(Integer.valueOf(1));
        KnowledgeChunk old2 = new KnowledgeChunk();
        old2.setId(22L);
        old2.setDocumentKey("old-key");
        old2.setVersion(Integer.valueOf(1));
        when(repo.findByTenantIdAndDocumentHash(eq(7L), anyString()))
                .thenReturn(Collections.<KnowledgeChunk>emptyList());
        when(repo.findByTenantIdAndSourceAndDocumentTitle(7L, "prices.txt", "Prices"))
                .thenReturn(Arrays.asList(old1, old2));
        when(repo.countByTenantId(7L)).thenReturn(2L);

        KnowledgeIngestService.IngestResult result = service(rag, repo)
                .ingestTextResult(tenant(), "Prices", "Facial - RM219", "prices.txt", "new-key", null);

        assertFalse(result.isDuplicate());
        assertEquals(2, result.getReplacedChunks());
        assertEquals(2, result.getVersion());
        assertEquals(Collections.singletonList("old-key"), result.getReplacedDocumentKeys());
        assertTrue(result.getWarning().contains("Replaced"));
        verify(repo).deleteAll(anyList());

        ArgumentCaptor<KnowledgeChunkMeta> meta = ArgumentCaptor.forClass(KnowledgeChunkMeta.class);
        verify(rag).ingest(any(), anyString(), anyString(), eq("prices.txt"), eq("new-key"),
                eq("Prices"), meta.capture());
        assertEquals(Integer.valueOf(2), meta.getValue().getVersion());
        assertEquals(Integer.valueOf(0), meta.getValue().getChunkIndex());
        assertEquals(64, meta.getValue().getContentHash().length());
        assertEquals(result.getDocumentHash(), meta.getValue().getDocumentHash());
        assertNotNull(meta.getValue().getEffectiveAt());
        assertEquals(KnowledgeChunkMeta.PIPELINE_VERSION, meta.getValue().getPipelineVersion());
        assertEquals("nuvo", meta.getValue().getUploadedBy());
    }

    @Test
    void manualNotesWithSameTitleDoNotReplaceEachOther() {
        RagService rag = mock(RagService.class);
        KnowledgeChunkRepository repo = mock(KnowledgeChunkRepository.class);
        when(repo.findByTenantIdAndDocumentHash(eq(7L), anyString()))
                .thenReturn(Collections.<KnowledgeChunk>emptyList());
        KnowledgeIngestService.IngestResult result = service(rag, repo)
                .ingestTextResult(tenant(), "Prices", "Facial - RM199", "manual", null, null);
        assertEquals(1, result.getChunks());
        assertEquals(0, result.getReplacedChunks());
        verify(repo, never()).findByTenantIdAndSourceAndDocumentTitle(anyLong(), anyString(), anyString());
        verify(repo, never()).deleteAll(anyList());
    }

    @Test
    void partialOverlapWarnsInsteadOfSilentlyDuplicating() {
        RagService rag = mock(RagService.class);
        KnowledgeChunkRepository repo = mock(KnowledgeChunkRepository.class);
        when(repo.findByTenantIdAndDocumentHash(eq(7L), anyString()))
                .thenReturn(Collections.<KnowledgeChunk>emptyList());
        when(repo.findByTenantIdAndContentHashIn(eq(7L), anyList()))
                .thenReturn(Collections.singletonList(new KnowledgeChunk()));
        KnowledgeIngestService.IngestResult result = service(rag, repo)
                .ingestTextResult(tenant(), "Notes", "Facial - RM199", "manual", null, null);
        assertFalse(result.isDuplicate());
        assertTrue(result.getWarning().contains("identical to knowledge already stored"));
    }

    @Test
    void branchVisibilityKeepsCompanyWideAndOwnBranchOnly() throws Exception {
        Method visible = RagServiceImpl.class.getDeclaredMethod(
                "branchVisible", Long.class, Long.class);
        visible.setAccessible(true);
        assertEquals(Boolean.TRUE, visible.invoke(null, null, 5L));
        assertEquals(Boolean.TRUE, visible.invoke(null, 5L, 5L));
        assertEquals(Boolean.FALSE, visible.invoke(null, 6L, 5L));
        assertEquals(Boolean.TRUE, visible.invoke(null, 6L, null));

        Field sql = PgVectorSql.class.getDeclaredField("NEAREST_CHUNKS_BRANCH_SQL");
        sql.setAccessible(true);
        String branchSql = (String) sql.get(null);
        assertTrue(branchSql.contains("tenant_id = ?"));
        assertTrue(branchSql.contains("branch_id IS NULL OR branch_id = ?"));
    }

    @Test
    void newMetadataColumnsAreNullableForOldDatabase() throws Exception {
        List<String> chunkFields = Arrays.asList("contentHash", "documentHash", "version",
                "effectiveAt", "sectionPath", "chunkIndex", "pipelineVersion", "uploadedBy");
        for (String name : chunkFields) {
            Field field = KnowledgeChunk.class.getDeclaredField(name);
            Column column = field.getAnnotation(Column.class);
            assertNotNull(column, name);
            assertTrue(column.nullable(), name + " must stay nullable for old rows");
        }
        List<String> docFields = Arrays.asList("contentHash", "version", "effectiveAt",
                "pipelineVersion", "uploadedBy");
        for (String name : docFields) {
            Field field = KnowledgeDocument.class.getDeclaredField(name);
            Column column = field.getAnnotation(Column.class);
            assertNotNull(column, name);
            assertTrue(column.nullable(), name + " must stay nullable for old rows");
        }
    }

    @Test
    void emptyAndHistoryStatesBehave() {
        // Empty content is rejected before anything is stored.
        RagService rag = mock(RagService.class);
        KnowledgeChunkRepository repo = mock(KnowledgeChunkRepository.class);
        try {
            service(rag, repo).ingestTextResult(tenant(), "Prices", "  ", "manual", null, null);
            throw new AssertionError("empty content should be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("No text"));
        }
        // History rows without metadata (null version) count as version 1.
        KnowledgeChunk legacy = new KnowledgeChunk();
        legacy.setId(31L);
        legacy.setDocumentKey("legacy-key");
        when(repo.findByTenantIdAndDocumentHash(eq(7L), anyString()))
                .thenReturn(Collections.<KnowledgeChunk>emptyList());
        when(repo.findByTenantIdAndSourceAndDocumentTitle(7L, "old.txt", "Old"))
                .thenReturn(new ArrayList<KnowledgeChunk>(Collections.singletonList(legacy)));
        KnowledgeIngestService.IngestResult result = service(rag, repo)
                .ingestTextResult(tenant(), "Old", "New text here", "old.txt", null, null);
        assertEquals(2, result.getVersion());
    }
}
