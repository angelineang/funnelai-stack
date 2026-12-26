package com.clinicbot.service;

import com.clinicbot.service.impl.RagServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tiered rerank routing: simple/high-confidence questions must not pay the rerank
 * call; complex or low-confidence retrieval reranks Top30 down to Top3.
 */
class RerankTierTest {

    @Test
    void simpleConfidentQuestionSkipsRerank() {
        assertFalse(RagServiceImpl.needsRerank("What time do you open?", 0.82d, 0.60d, 20, 3));
        assertFalse(RagServiceImpl.needsRerank("Where are you located?", 0.70d, 0.55d, 12, 3));
    }

    @Test
    void complexQuestionReranksEvenWhenConfident() {
        assertTrue(RagServiceImpl.needsRerank(
                "Compare Skin Booster versus Rejuran, which is better for dry skin?",
                0.82d, 0.60d, 20, 3));
        assertTrue(RagServiceImpl.needsRerank(
                "这个优惠包含什么？还有其他项目吗？", 0.82d, 0.60d, 20, 3));
        assertTrue(RagServiceImpl.needsRerank(
                "What does this package include and how long is each session?",
                0.82d, 0.60d, 20, 3));
    }

    @Test
    void lowConfidenceRetrievalReranks() {
        // Weak best hit.
        assertTrue(RagServiceImpl.needsRerank("Do you have parking?", 0.34d, 0.30d, 20, 3));
        // Strong but too close to call.
        assertTrue(RagServiceImpl.needsRerank("Do you have parking?", 0.80d, 0.77d, 20, 3));
        // No cosine evidence at all (keyword-only pool).
        assertTrue(RagServiceImpl.needsRerank("Do you have parking?", 0.0d, 0.0d, 20, 3));
    }

    @Test
    void emptyAndTinyPoolsNeverRerank() {
        assertFalse(RagServiceImpl.needsRerank("Compare A versus B?", 0.9d, 0.1d, 0, 3));
        assertFalse(RagServiceImpl.needsRerank("Compare A versus B?", 0.9d, 0.1d, 1, 3));
        assertFalse(RagServiceImpl.needsRerank("Compare A versus B?", 0.9d, 0.1d, 3, 3));
        assertFalse(RagServiceImpl.needsRerank(null, 0.0d, 0.0d, 0, 3));
        assertFalse(RagServiceImpl.needsRerank("", 0.0d, 0.0d, 2, 3));
    }

    @Test
    void duplicateSizedPoolAtFinalKSkipsRerank() {
        // Pool already at the final size: rerank cannot change membership.
        assertFalse(RagServiceImpl.needsRerank("Compare A versus B?", 0.4d, 0.39d, 5, 5));
        assertTrue(RagServiceImpl.needsRerank("Compare A versus B?", 0.4d, 0.39d, 6, 5));
    }

    @Test
    void finalKIsTop3ExceptPriceAndDetailKeepTopK() {
        assertEquals(3, RagServiceImpl.rerankFinalK("What time do you open?", 5));
        assertEquals(3, RagServiceImpl.rerankFinalK("Compare A versus B?", 5));
        assertEquals(5, RagServiceImpl.rerankFinalK("How much is Skin Booster?", 5));
        assertEquals(5, RagServiceImpl.rerankFinalK("What does this offer include?", 5));
        // Configured TopK below 3 never shrinks the simple tier.
        assertEquals(3, RagServiceImpl.rerankFinalK("How much is it?", 2));
    }

    @Test
    void longQuestionIsComplex() {
        StringBuilder sb = new StringBuilder("I have sensitive skin and ");
        while (sb.length() <= 240) {
            sb.append("I want to know more about the treatment and the downtime ");
        }
        assertTrue(RagServiceImpl.isComplexQuestion(sb.toString()));
        assertFalse(RagServiceImpl.isComplexQuestion("What time do you open?"));
        assertFalse(RagServiceImpl.isComplexQuestion(null));
    }

    @Test
    void estimatedTokensScaleWithTextSent() {
        long small = RerankService.estimateTokens("price?", Arrays.asList("RM300"));
        long big = RerankService.estimateTokens("price?",
                Arrays.asList("RM300 for the full facial treatment package with consultation"));
        assertTrue(small >= 1L);
        assertTrue(big > small);
        assertEquals(1L, RerankService.estimateTokens(null, null));
    }
}
