package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouteScoreBookTest {

    private static final List<String> WRITTEN = Arrays.asList("claude", "openai", "gemini");

    @Test
    void noScoresKeepTheWrittenOrder() {
        assertEquals(WRITTEN, RouteScoreBook.EMPTY.order("healthcare", "GENERAL", WRITTEN));
    }

    @Test
    void earlyLossesMoveAModelBelowNeutralWithoutWaitingForMinScored() {
        RouteScoreBook book = RouteScoreBook.builder()
                .put("healthcare", "GENERAL", "claude", 0, 3)
                .build();
        assertEquals(Arrays.asList("openai", "gemini", "claude"), book.order("healthcare", "GENERAL", WRITTEN));
        // Beta(1,4) mean = 1/5
        assertEquals(0.2d, book.rate("healthcare", "GENERAL", "claude"), 0.0001d);
        assertEquals(RouteScoreBook.NEUTRAL, book.rate("healthcare", "GENERAL", "openai"), 0.0001d);
    }

    @Test
    void aPoorRecordDropsBelowModelsWithNoRecord() {
        RouteScoreBook book = RouteScoreBook.builder().put("healthcare", "GENERAL", "claude", 5, 15).build();
        assertEquals(Arrays.asList("openai", "gemini", "claude"), book.order("healthcare", "GENERAL", WRITTEN));
    }

    @Test
    void aGoodRecordRisesAboveModelsWithNoRecord() {
        RouteScoreBook book = RouteScoreBook.builder().put("healthcare", "GENERAL", "gemini", 18, 2).build();
        assertEquals(Arrays.asList("gemini", "claude", "openai"), book.order("healthcare", "GENERAL", WRITTEN));
    }

    @Test
    void twoRecordsAreComparedAndEqualMeansKeepTheWrittenOrder() {
        RouteScoreBook better = RouteScoreBook.builder()
                .put("healthcare", "GENERAL", "claude", 12, 8)
                .put("healthcare", "GENERAL", "openai", 27, 3)
                .build();
        assertEquals(Arrays.asList("openai", "claude", "gemini"), better.order("healthcare", "GENERAL", WRITTEN));

        // Same good/bad → same Beta mean → stable written order.
        RouteScoreBook equal = RouteScoreBook.builder()
                .put("healthcare", "GENERAL", "claude", 16, 4)
                .put("healthcare", "GENERAL", "openai", 16, 4)
                .build();
        assertEquals(WRITTEN, equal.order("healthcare", "GENERAL", WRITTEN));
    }

    @Test
    void anotherIndustryOrRuleIsNotAffected() {
        RouteScoreBook book = RouteScoreBook.builder().put("Healthcare", "general", "Claude", 2, 30).build();
        assertEquals(Arrays.asList("openai", "gemini", "claude"), book.order("healthcare", "GENERAL", WRITTEN));
        assertEquals(WRITTEN, book.order("fnb", "GENERAL", WRITTEN));
        assertEquals(WRITTEN, book.order("healthcare", "TECHNICAL", WRITTEN));
        assertEquals(WRITTEN, book.order(null, "GENERAL", WRITTEN));
    }

    @Test
    void blankLegacyIndustrySharesTheOtherKey() {
        RouteScoreBook book = RouteScoreBook.builder().put(null, "GENERAL", "claude", 1, 29).build();
        assertEquals(Arrays.asList("openai", "gemini", "claude"), book.order("  ", "GENERAL", WRITTEN));
        assertEquals(Arrays.asList("openai", "gemini", "claude"), book.order("other", "GENERAL", WRITTEN));
        assertEquals("other", RouteScoreBook.industryKey(null));
        assertEquals("other", RouteScoreBook.industryKey("none"));
        assertEquals("healthcare", RouteScoreBook.industryKey("Healthcare"));
    }

    @Test
    void similarPastQuestionsReplaceTheGeneralRecordForThatQuestion() {
        RouteScoreBook general = RouteScoreBook.builder().put("healthcare", "GENERAL", "claude", 30, 0).build();
        assertEquals(WRITTEN, general.order("healthcare", "GENERAL", WRITTEN));

        Map<String, int[]> similar = new HashMap<String, int[]>();
        similar.put("claude", new int[] {1, 5});
        RouteScoreBook forQuestion = general.withSimilar(similar);
        assertEquals(Arrays.asList("openai", "gemini", "claude"), forQuestion.order("healthcare", "GENERAL", WRITTEN));
        assertEquals(WRITTEN, general.order("healthcare", "GENERAL", WRITTEN));
    }

    @Test
    void tooFewSimilarPastQuestionsFallBackToTheGeneralRecord() {
        RouteScoreBook general = RouteScoreBook.builder().put("healthcare", "GENERAL", "claude", 30, 0).build();
        Map<String, int[]> similar = new HashMap<String, int[]>();
        similar.put("claude", new int[] {0, RouteExamples.MIN_SIMILAR - 1});
        RouteScoreBook forQuestion = general.withSimilar(similar);
        assertEquals(WRITTEN, forQuestion.order("healthcare", "GENERAL", WRITTEN));
        // Beta(31,1) mean = 31/32
        assertEquals(31.0d / 32.0d, forQuestion.rate("healthcare", "GENERAL", "claude"), 0.0001d);
    }

    @Test
    void similarPastQuestionsWorkWithNoGeneralRecordAtAll() {
        Map<String, int[]> similar = new HashMap<String, int[]>();
        similar.put("gemini", new int[] {6, 0});
        RouteScoreBook forQuestion = RouteScoreBook.EMPTY.withSimilar(similar);
        assertEquals(Arrays.asList("gemini", "claude", "openai"), forQuestion.order("healthcare", "GENERAL", WRITTEN));
    }

    @Test
    void learningActiveAsSoonAsAnyModelHasScores() {
        Instant newer = Instant.parse("2026-04-10T04:00:00Z");
        Instant older = Instant.parse("2026-04-09T04:00:00Z");
        RouteScoreBook book = RouteScoreBook.builder()
                .put("healthcare", "GENERAL", "claude", 10, 5, older)
                .put("healthcare", "GENERAL", "openai", 12, 2, newer)
                .build();
        assertTrue(book.learningActive("healthcare", "GENERAL", WRITTEN));
        assertEquals(newer, book.lastUpdated("healthcare", "GENERAL"));

        RouteScoreBook ready = RouteScoreBook.builder()
                .put("healthcare", "GENERAL", "openai", 1, 0, newer)
                .build();
        assertTrue(ready.learningActive("healthcare", "GENERAL", WRITTEN));
        assertFalse(RouteScoreBook.EMPTY.learningActive("healthcare", "GENERAL", WRITTEN));
        assertNull(RouteScoreBook.EMPTY.lastUpdated("healthcare", "GENERAL"));
    }

    @Test
    void thompsonWithNoEvidenceKeepsTheWrittenOrder() {
        assertEquals(WRITTEN, RouteScoreBook.EMPTY.thompsonOrder("healthcare", "GENERAL", WRITTEN, new Random(1)));
    }

    @Test
    void thompsonUsuallyPrefersAStrongRecord() {
        RouteScoreBook book = RouteScoreBook.builder()
                .put("healthcare", "GENERAL", "claude", 40, 2)
                .put("healthcare", "GENERAL", "openai", 2, 40)
                .build();
        int claudeFirst = 0;
        Random random = new Random(7);
        for (int i = 0; i < 100; i++) {
            if ("claude".equals(book.thompsonOrder("healthcare", "GENERAL", WRITTEN, random).get(0))) {
                claudeFirst++;
            }
        }
        assertTrue(claudeFirst >= 80, "claudeFirst=" + claudeFirst);
        // Beta-mean leaderboard still ranks claude first.
        assertEquals(Arrays.asList("claude", "gemini", "openai"), book.order("healthcare", "GENERAL", WRITTEN));
    }
}
