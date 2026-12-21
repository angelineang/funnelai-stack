package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.ChatLog;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
