package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RagPassageFilterTest {

    private static final double LEXICAL_FLOOR = 0.8d;

    @Test
    void dropsTheMediocreTailAndKeepsTheCloseHits() {
        List<RagPassage> kept = RagPassageFilter.keep(cosines(0.50d, 0.48d, 0.22d, 0.21d, 0.20d), 5, LEXICAL_FLOOR);
        assertEquals(2, kept.size());
        assertEquals(0.50d, kept.get(0).getCosine(), 0.0001d);
        assertEquals(0.48d, kept.get(1).getCosine(), 0.0001d);
    }

    @Test
    void dropsEveryPassageWhenTheBestIsOffTopic() {
        List<RagPassage> kept = RagPassageFilter.keep(cosines(0.20d, 0.18d, 0.11d), 5, LEXICAL_FLOOR);
        assertTrue(kept.isEmpty());
    }

    @Test
    void keepsABorderlineBestAndDropsWhatFallsUnderTheFloor() {
        List<RagPassage> kept = RagPassageFilter.keep(cosines(0.33d, 0.25d), 5, LEXICAL_FLOOR);
        assertEquals(1, kept.size());
        assertEquals(0.33d, kept.get(0).getCosine(), 0.0001d);
    }

    @Test
    void keepsAKeywordHitThatTheVectorScoreMissed() {
        RagPassage exact = passage("SKU-14", 0.0d);
        exact.setKeyword(true);
        exact.setLexical(3.0d);
        RagPassage weak = passage("other", 0.0d);
        weak.setKeyword(true);
        weak.setLexical(1.0d);
        List<RagPassage> kept = RagPassageFilter.keep(Arrays.asList(exact, weak), 5, LEXICAL_FLOOR);
        assertEquals(1, kept.size());
        assertEquals("SKU-14", kept.get(0).getContent());
    }

    @Test
    void neighborUsesTheSeedCosine() {
        RagPassage strong = passage("seed", 0.80d);
        RagPassage next = passage("next line", 0.80d);
        next.setNeighbor(true);
        RagPassage stray = passage("stray", 0.10d);
        stray.setNeighbor(true);
        List<RagPassage> kept = RagPassageFilter.keep(Arrays.asList(strong, next, stray), 5, LEXICAL_FLOOR);
        assertEquals(2, kept.size());
        assertEquals("seed", kept.get(0).getContent());
        assertEquals("next line", kept.get(1).getContent());
    }

    @Test
    void doesNotPadBackUpToFive() {
        List<RagPassage> kept = RagPassageFilter.keep(cosines(0.80d, 0.40d), 5, LEXICAL_FLOOR);
        assertEquals(1, kept.size());
    }

    @Test
    void telemetryLineHasCountsAndNoCustomerText() {
        assertTrue(RagPassageFilter.TELEMETRY_ACTION.length() <= 128);
        assertEquals("rag.retrieve", RagPassageFilter.TELEMETRY_ACTION);
        String greet = RagPassageFilter.telemetryDetail(false, 0, 0, false, "greet");
        String ask = RagPassageFilter.telemetryDetail(true, 5, 2, true, "ask");
        assertEquals("retrieved=0;before=0;after=0;usedKb=0;path=greet", greet);
        assertEquals("retrieved=1;before=5;after=2;usedKb=1;path=ask", ask);
        assertFalse(ask.contains("token"));
        assertFalse(greet.contains("hi"));
    }

    private static List<RagPassage> cosines(double... scores) {
        List<RagPassage> out = new ArrayList<RagPassage>();
        for (int i = 0; i < scores.length; i++) {
            out.add(passage("p" + i, scores[i]));
        }
        return out;
    }

    private static RagPassage passage(String content, double cosine) {
        RagPassage passage = new RagPassage();
        passage.setContent(content);
        passage.setCosine(cosine);
        return passage;
    }
}
