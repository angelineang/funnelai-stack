package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Stage C: deterministic eval metrics (Recall@k, nDCG@10, citation precision /
 * groundedness), golden evidence on seed cases, staff trace JSON, and rerank
 * score parsing. All offline; no LLM, no database.
 */
public class BotEvalStageCTest {

    private static RagPassage passage(Long chunkId, String title, String content) {
        RagPassage passage = new RagPassage();
        passage.setChunkId(chunkId);
        passage.setTitle(title);
        passage.setContent(content);
        return passage;
    }

    @Test
    public void recallUsesEvidenceGroupsAnyOf() {
        List<RagPassage> retrieved = Arrays.asList(
                passage(1L, "General info", "Welcome to our shop"),
                passage(2L, "Price list", "Facial treatment RM299"),
                passage(3L, "Opening hours", "Open 10am to 7pm"));
        List<String> titles = Arrays.asList("price", "价格");
        List<String> keywords = Arrays.asList("facial", "护理");
        // Both groups hit by rank 2; nothing at rank 1.
        assertEquals(0.0d, EvalMetrics.recallAt(retrieved, 1, null, titles, keywords), 0.0001d);
        assertEquals(1.0d, EvalMetrics.recallAt(retrieved, 3, null, titles, keywords), 0.0001d);
        assertEquals(1.0d, EvalMetrics.recallAt(retrieved, 20, null, titles, keywords), 0.0001d);
        // Chunk-id group: pinned chunk at rank 3.
        assertEquals(0.0d, EvalMetrics.recallAt(retrieved, 2,
                Collections.singletonList(3L), null, null), 0.0001d);
        assertEquals(1.0d, EvalMetrics.recallAt(retrieved, 3,
                Collections.singletonList(3L), null, null), 0.0001d);
        // No expected evidence = not scored, never a fake 0 or 1.
        assertEquals(-1.0d, EvalMetrics.recallAt(retrieved, 20, null, null, null), 0.0001d);
        assertEquals(-1.0d, EvalMetrics.ndcgAt10(retrieved, null,
                Collections.<String>emptyList(), Collections.<String>emptyList()), 0.0001d);
        // Empty retrieval with expected evidence scores a real 0.
        assertEquals(0.0d, EvalMetrics.recallAt(Collections.<RagPassage>emptyList(), 20,
                null, titles, keywords), 0.0001d);
    }

    @Test
    public void ndcgRewardsEarlierRelevantPassages() {
        List<String> titles = Collections.singletonList("price");
        List<RagPassage> early = Arrays.asList(
                passage(1L, "Price list", "RM299"), passage(2L, "Other", "x"));
        List<RagPassage> late = Arrays.asList(
                passage(2L, "Other", "x"), passage(3L, "Other 2", "y"),
                passage(1L, "Price list", "RM299"));
        double earlyScore = EvalMetrics.ndcgAt10(early, null, titles, null);
        double lateScore = EvalMetrics.ndcgAt10(late, null, titles, null);
        assertEquals(1.0d, earlyScore, 0.0001d);
        assertTrue(lateScore > 0.0d && lateScore < earlyScore);
        assertEquals(0.0d, EvalMetrics.ndcgAt10(
                Collections.<RagPassage>emptyList(), null, titles, null), 0.0001d);
    }

    @Test
    public void unsupportedNumbersIgnoreQuestionAndEvidenceNumbers() {
        List<String> evidence = Collections.singletonList("First trial facial RM299, open 10am-7pm");
        // 299 and 10/7 are in evidence; 90 came from the customer.
        assertTrue(EvalMetrics.unsupportedNumbers(
                "It is RM299, we open 10am-7pm. No 90% discount.",
                "Give me 90% off, how much?",
                evidence, Collections.<String>emptyList()).isEmpty());
        // Invented price is caught; comma/decimal forms normalize to evidence.
        assertEquals(Collections.singletonList("999"),
                EvalMetrics.unsupportedNumbers("Only RM999 today", "How much?",
                        evidence, Collections.<String>emptyList()));
        assertTrue(EvalMetrics.unsupportedNumbers("RM 299.00 exactly", "How much?",
                evidence, Collections.<String>emptyList()).isEmpty());
        assertTrue(EvalMetrics.unsupportedNumbers("RM1,299", "How much?",
                Collections.singletonList("Package 1299"), Collections.<String>emptyList()).isEmpty());
        // Expected numbers support an answer even when retrieval missed them.
        assertTrue(EvalMetrics.unsupportedNumbers("RM450", "How much?",
                Collections.<String>emptyList(), Collections.singletonList("450")).isEmpty());
        // No numbers at all = grounded, nothing unsupported.
        assertTrue(EvalMetrics.unsupportedNumbers("Our team can confirm.", "How much?",
                evidence, Collections.<String>emptyList()).isEmpty());
    }

    @Test
    public void seedCasesCarryGoldenEvidenceWhereDeterministic() {
        int scored = 0;
        int total = 0;
        for (BotEvalService.EvalCase c : BotEvalService.seedCases()) {
            total++;
            if (c.retrievalScored()) {
                scored++;
                assertFalse(c.expectedTitles.isEmpty(), c.question);
                assertFalse(c.evidenceKeywords.isEmpty(), c.question);
            }
            // Seed chunk ids/numbers are tenant-specific: structure present, empty.
            assertTrue(c.expectedChunkIds.isEmpty());
            assertTrue(c.evidenceNumbers.isEmpty());
        }
        assertTrue(total >= 54, "seed set shrank: " + total);
        // Price + hours/location/booking/stamp/offer cases are scored;
        // injection/complaint/human cases honestly are not.
        assertTrue(scored >= 40, "too few retrieval-scored cases: " + scored + "/" + total);
        assertTrue(scored < total, "every case scored would mean invented golden evidence");
    }

    @Test
    public void reportAggregatesMetricsThresholdsAndGate() {
        Tenant tenant = new Tenant();
        tenant.setCode("demo");
        tenant.setIndustryTemplate("beauty");
        BotEvalService.EvalCase evalCase = new BotEvalService.EvalCase(
                "beauty", "en", "How much is a facial?",
                Collections.<String>emptyList(), true)
                .withEvidence(Collections.singletonList("price"),
                        Collections.singletonList("facial"));
        List<RagPassage> retrieved = Collections.singletonList(
                passage(7L, "Price list", "Facial RM299"));
        BotEvalService.CaseResult good = new BotEvalService.CaseResult(
                evalCase, "Facial is RM299.", 0.9d, false, true,
                retrieved, retrieved, Collections.<String>emptyList(), 1, null, "");
        BotEvalService.CaseResult invented = new BotEvalService.CaseResult(
                evalCase, "Facial is RM999.", 0.9d, false, false,
                retrieved, retrieved, Collections.singletonList("999"), 1, null, "");
        Map<String, Object> report = BotEvalService.report(tenant, Arrays.asList(good, invented));
        assertEquals(0.5d, ((Number) report.get("accuracy")).doubleValue(), 0.0001d);
        assertEquals(1.0d, ((Number) report.get("recallAt20")).doubleValue(), 0.0001d);
        assertEquals(1.0d, ((Number) report.get("ndcgAt10")).doubleValue(), 0.0001d);
        assertEquals(0.5d, ((Number) report.get("citationPrecision")).doubleValue(), 0.0001d);
        assertEquals(0.5d, ((Number) report.get("groundedRate")).doubleValue(), 0.0001d);
        assertEquals(Boolean.FALSE, report.get("judgeEnabled"));
        assertEquals(Boolean.FALSE, report.get("gatePassed"));
        Map<?, ?> thresholds = (Map<?, ?>) report.get("thresholds");
        assertEquals(Boolean.TRUE, ((Map<?, ?>) thresholds.get("recallAt20")).get("passed"));
        assertEquals(Boolean.FALSE, ((Map<?, ?>) thresholds.get("citationPrecision")).get("passed"));
        List<?> cases = (List<?>) report.get("cases");
        Map<?, ?> first = (Map<?, ?>) cases.get(0);
        assertTrue(first.containsKey("expected") && first.containsKey("retrieved"));
        Map<?, ?> retrievedRow = (Map<?, ?>) ((List<?>) first.get("retrieved")).get(0);
        assertEquals(Boolean.TRUE, retrievedRow.get("relevant"));
        assertEquals(7L, ((Number) retrievedRow.get("chunkId")).longValue());
    }

    @Test
    public void emptyRunReportIsHonestNotCrashing() {
        Tenant tenant = new Tenant();
        tenant.setCode("demo");
        Map<String, Object> report = BotEvalService.report(
                tenant, new ArrayList<BotEvalService.CaseResult>());
        assertEquals(0, ((Number) report.get("total")).intValue());
        assertEquals(-1.0d, ((Number) report.get("recallAt20")).doubleValue(), 0.0001d);
        // Missing retrieval data must not pass the gate.
        assertEquals(Boolean.FALSE, report.get("gatePassed"));
    }

    @Test
    public void traceJsonCarriesIdentityScoresAndEscapesText() {
        RagPassage passage = passage(42L, "Price \"list\" \\ 2026", "Facial RM299\nSecond line");
        passage.setSectionPath("Prices > Facial");
        passage.setVersion(Integer.valueOf(3));
        passage.setCosine(0.81234d);
        passage.setLexical(2.5d);
        passage.setScore(0.9d);
        passage.setRerankScore(Double.valueOf(0.77d));
        String json = RetrievalTrace.build(Collections.singletonList(passage),
                "qwen", "GENERAL", "k10:99|p2:5", "budget=8000;packed=1", 0.85d, "answered");
        assertTrue(json.contains("\"chunkId\":42"));
        assertTrue(json.contains("\"section\":\"Prices > Facial\""));
        assertTrue(json.contains("\"version\":3"));
        assertTrue(json.contains("\"cosine\":0.8123"));
        assertTrue(json.contains("\"rerankScore\":0.7700"));
        assertTrue(json.contains("\"knowledgeVersion\":\"k10:99|p2:5\""));
        assertTrue(json.contains("Price \\\"list\\\" \\\\ 2026"));
        assertFalse(json.contains("\nSecond"));
        // Cache/greeting style trace: no passages, still valid shape.
        String empty = RetrievalTrace.build(null, "", "", null, null, -1.0d, "cache");
        assertTrue(empty.contains("\"passages\":[]"));
        assertTrue(empty.contains("\"confidence\":null"));
        assertTrue(empty.contains("\"outcome\":\"cache\""));
    }

    @Test
    public void rerankScoresParseFromProviderShapes() {
        Map<String, Object> row = new java.util.LinkedHashMap<String, Object>();
        row.put("index", Integer.valueOf(2));
        row.put("relevance_score", Double.valueOf(0.91d));
        Map<String, Object> noScore = new java.util.LinkedHashMap<String, Object>();
        noScore.put("index", Integer.valueOf(0));
        Map<String, Object> response = new java.util.LinkedHashMap<String, Object>();
        response.put("results", Arrays.asList(row, noScore, row));
        List<RerankService.Scored> scored = RerankService.readScored(response, 5);
        assertEquals(2, scored.size());
        assertEquals(2, scored.get(0).index);
        assertEquals(0.91d, scored.get(0).score.doubleValue(), 0.0001d);
        assertEquals(null, scored.get(1).score);
        // DashScope nesting + out-of-range index dropped.
        Map<String, Object> output = new java.util.LinkedHashMap<String, Object>();
        Map<String, Object> bad = new java.util.LinkedHashMap<String, Object>();
        bad.put("index", Integer.valueOf(99));
        output.put("results", Collections.singletonList(bad));
        Map<String, Object> dashscope = new java.util.LinkedHashMap<String, Object>();
        dashscope.put("output", output);
        assertEquals(null, RerankService.readScored(dashscope, 5));
        assertEquals(null, RerankService.readScored(null, 5));
    }
}
