package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ConfidenceScorerTest {

    private static RagPassage passage(double cosine, double lexical) {
        RagPassage p = new RagPassage();
        p.setContent("note");
        p.setCosine(cosine);
        p.setLexical(lexical);
        return p;
    }

    @Test
    public void strongRetrievalAnswersDirectly() {
        ConfidenceScorer.Result r = ConfidenceScorer.score(
                Arrays.asList(passage(0.82, 3.0), passage(0.40, 0.5)), -1, false, false, 0.35, 0.18);
        assertEquals(ConfidenceScorer.BAND_HIGH, r.band);
        assertEquals(ConfidenceScorer.ACTION_ANSWER, r.action);
        assertTrue(r.score > 0.7);
    }

    @Test
    public void weakRetrievalClarifies() {
        ConfidenceScorer.Result r = ConfidenceScorer.score(
                Collections.singletonList(passage(0.12, 0.0)), -1, false, false, 0.35, 0.18);
        assertEquals(ConfidenceScorer.ACTION_CLARIFY, r.action);
    }

    @Test
    public void noKnowledgePriceQuestionHandsOver() {
        ConfidenceScorer.Result r = ConfidenceScorer.score(
                Collections.<RagPassage>emptyList(), -1, false, false, 0.35, 0.18);
        assertEquals(ConfidenceScorer.BAND_LOW, r.band);
        assertEquals(ConfidenceScorer.ACTION_HANDOVER, r.action);
    }

    @Test
    public void generalAnswerIsMediumNotHandover() {
        ConfidenceScorer.Result r = ConfidenceScorer.score(
                Collections.<RagPassage>emptyList(), -1, false, true, 0.35, 0.18);
        assertEquals(ConfidenceScorer.ACTION_ANSWER, r.action);
    }

    @Test
    public void llmErrorAndCache() {
        assertEquals(0.0, ConfidenceScorer.score(
                Arrays.asList(passage(0.9, 5)), -1, true, false, 0.35, 0.18).score, 0.001);
        assertTrue(ConfidenceScorer.score(null, 0.95, false, false, 0.35, 0.18).score >= 0.85);
    }
}
