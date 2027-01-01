package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.GeoCheck;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TokenUsageServiceTest {

    private static ChatLog row(LocalDate day, int tokens, boolean cache, boolean deterministic,
                               String intent, String model, String outcome) {
        ChatLog log = new ChatLog();
        log.setQuestion("q");
        log.setAnswer("a");
        log.setTokensUsed(tokens);
        log.setCacheHit(cache);
        log.setDeterministic(deterministic);
        log.setIntent(intent);
        log.setReplyModel(model);
        log.setOutcome(outcome);
        log.setCreatedAt(day.atTime(12, 0).atZone(TokenUsageService.KL).toInstant());
        return log;
    }

    @Test
    public void aggregatesTokensCacheDeterministicAndCost() {
        LocalDate today = LocalDate.of(2026, 12, 21);
        List<ChatLog> rows = Arrays.asList(
                row(today, 2000, false, false, "price", "openai", "answered"),
                row(today, 0, true, false, "hours", null, "cache"),
                row(today, 0, false, true, "stamp", null, "deterministic"),
                row(today.minusDays(1), 1000, false, false, "booking", "claude", "handover"));
        Map<String, Object> out = TokenUsageService.summarize(rows, today, 30, new AppProperties.TokenUsage());
        Map<?, ?> total = (Map<?, ?>) out.get("total");
        assertEquals(4, total.get("replies"));
        assertEquals(3000L, total.get("tokens"));
        assertEquals(750.0d, total.get("tokensPerReply"));
        assertEquals(25.0d, total.get("cacheHitPercent"));
        assertEquals(25.0d, total.get("deterministicPercent"));
        assertEquals(25.0d, total.get("handoverPercent"));
        // 2k openai @0.01 + 1k claude @0.05 = 0.07 RM estimate
        assertEquals(0.07d, total.get("estimatedCostRm"));
        assertEquals(30, ((List<?>) out.get("daily")).size());
        assertTrue(((List<?>) out.get("byIntent")).size() >= 4);
        assertTrue(((List<?>) out.get("byModel")).size() >= 3);
    }

    @Test
    public void savedEstimateCountsCacheAndDeterministicNotHandover() {
        LocalDate today = LocalDate.of(2026, 12, 31);
        java.util.List<ChatLog> rows = Arrays.asList(
                row(today, 1000, false, false, "general", "gemini", "answered"),
                row(today, 0, true, false, "general", null, "cache"),
                row(today, 0, false, true, "greeting", "deterministic", "greeting"),
                row(today, 0, false, true, "handover", null, "handover"));
        Map<String, Object> out = TokenUsageService.summarize(rows, today, 30, new AppProperties.TokenUsage());
        Map<?, ?> total = (Map<?, ?>) out.get("total");
        assertEquals(2, total.get("savedReplies"));
        // 1000 tokens / 1 LLM reply * 2 saved replies.
        assertEquals(2000L, total.get("estimatedSavedTokens"));
        assertEquals(Boolean.TRUE, total.get("savedIsEstimate"));
    }

    @Test
    public void rerankSplitIsAuxiliaryAndOldRowsAreZero() {
        LocalDate today = LocalDate.of(2026, 12, 27);
        ChatLog complex = row(today, 2000, false, false, "general", "openai", "answered");
        complex.setRerankCalls(2);
        complex.setRerankFailures(1);
        complex.setRerankDocuments(45);
        complex.setRerankEstimatedTokens(900);
        complex.setRerankLatencyMs(800);
        // Old/history row: rerank columns default 0, must still aggregate normally.
        ChatLog history = row(today.minusDays(1), 1000, false, false, "price", "openai", "answered");
        // Duplicate-sized rerank on a second reply sums, never double-counts LLM tokens.
        ChatLog complex2 = row(today, 500, false, false, "general", "openai", "answered");
        complex2.setRerankCalls(1);
        complex2.setRerankDocuments(30);
        complex2.setRerankEstimatedTokens(600);
        complex2.setRerankLatencyMs(400);
        Map<String, Object> out = TokenUsageService.summarize(
                Arrays.asList(complex, history, complex2), today, 7, new AppProperties.TokenUsage());
        Map<?, ?> total = (Map<?, ?>) out.get("total");
        assertEquals(3500L, total.get("tokens"));
        Map<?, ?> rerank = (Map<?, ?>) out.get("rerank");
        assertEquals(3L, rerank.get("calls"));
        assertEquals(1L, rerank.get("failures"));
        assertEquals(75L, rerank.get("documentsRanked"));
        assertEquals(1500L, rerank.get("estimatedTokens"));
        assertEquals(400L, rerank.get("averageLatencyMs"));
        assertEquals(2, rerank.get("repliesWithRerank"));
        Map<?, ?> rerankToday = (Map<?, ?>) out.get("rerankToday");
        assertEquals(3L, rerankToday.get("calls"));
        // Empty state: no rows -> rerank zeros, no divide-by-zero.
        Map<String, Object> empty = TokenUsageService.summarize(
                Arrays.<ChatLog>asList(), today, 7, new AppProperties.TokenUsage());
        Map<?, ?> emptyRerank = (Map<?, ?>) empty.get("rerank");
        assertEquals(0L, emptyRerank.get("calls"));
        assertEquals(0L, emptyRerank.get("averageLatencyMs"));
    }

    @Test
    public void klDayBoundaryAndSpikeAlert() {
        LocalDate today = LocalDate.of(2026, 12, 21);
        java.util.List<ChatLog> rows = new java.util.ArrayList<ChatLog>();
        for (int i = 1; i <= 3; i++) {
            rows.add(row(today.minusDays(i), 1000, false, false, "general", "openai", "answered"));
        }
        for (int i = 0; i < 3; i++) {
            rows.add(row(today, 2000, false, false, "general", "openai", "answered"));
        }
        Map<String, Object> out = TokenUsageService.summarize(rows, today, 7, new AppProperties.TokenUsage());
        assertEquals(Boolean.TRUE, out.get("alert"));
        assertEquals(1000.0d, out.get("baselineTokensPerReply"));
    }

    @Test
    public void oldRowsDeriveIntentAndDeterministic() {
        LocalDate today = LocalDate.of(2026, 12, 21);
        ChatLog old = row(today, 0, false, false, null, null, null);
        old.setQuestion("How much is it?");
        Map<String, Object> out = TokenUsageService.summarize(
                Arrays.asList(old), today, 7, new AppProperties.TokenUsage());
        Map<?, ?> total = (Map<?, ?>) out.get("total");
        assertEquals(100.0d, total.get("deterministicPercent"));
        List<?> byIntent = (List<?>) out.get("byIntent");
        assertEquals("price", ((Map<?, ?>) byIntent.get(0)).get("key"));
    }

    @Test
    public void rerankStatusViewHandlesMissingService() {
        Map<String, Object> status = TokenUsageService.rerankStatusView(null);
        assertEquals(Boolean.FALSE, status.get("enabled"));
        assertEquals("", status.get("provider"));
        assertEquals("", status.get("model"));
        assertEquals("2026-12-27", status.get("meteringSince"));
        assertFalse(status.containsKey("apiKey"));
    }

    @Test
    public void geoSearchMeteringCountsCallsCostAndSkipsCachedAndOldRows() {
        GeoCheck call = new GeoCheck();
        call.setEngine("YOUCOM");
        call.setTokens(120);
        call.setCostRm(0.022d);
        call.setMentioned(true);
        call.setCited(true);
        call.setCached(Boolean.FALSE);
        GeoCheck cached = new GeoCheck();
        cached.setEngine("YOUCOM");
        cached.setTokens(120);
        cached.setCostRm(0.022d);
        cached.setCached(Boolean.TRUE);
        GeoCheck old = new GeoCheck();
        old.setEngine("YOUCOM");
        Map<String, Object> out = TokenUsageService.geoSearchSummary(
                Arrays.asList(call, cached, old));
        assertEquals(2, out.get("calls"));
        assertEquals(120L, out.get("estimatedTokens"));
        assertEquals(0.022d, ((Number) out.get("estimatedCostRm")).doubleValue(), 0.0001d);
        assertEquals(1, out.get("mentioned"));
        Map<String, Object> empty = TokenUsageService.geoSearchSummary(null);
        assertEquals(0, empty.get("calls"));
    }
}
