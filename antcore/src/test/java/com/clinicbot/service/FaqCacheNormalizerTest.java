package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FaqCacheNormalizerTest {

    @Test
    void normalizedExactFaqIgnoresGreetingPolitenessAndFraming() {
        assertTrue(FaqCacheNormalizer.sameQuestion(
                "Hi, what is skin booster please?",
                "skin booster"));
        assertTrue(FaqCacheNormalizer.sameQuestion(
                "请问 skin booster 是什么？",
                "skin booster 是什么"));
        assertEquals("", FaqCacheNormalizer.normalize("hello please"));
    }

    @Test
    void closeEnoughKeepsNumbersAndContentDistinct() {
        assertTrue(FaqCacheNormalizer.closeEnough(
                "what does skin booster do for dry skin",
                "skin booster do dry skin"));
        assertFalse(FaqCacheNormalizer.closeEnough(
                "skin booster 1 session result",
                "skin booster 3 session result"));
        assertFalse(FaqCacheNormalizer.closeEnough(
                "skin booster downtime",
                "laser downtime recovery"));
    }
}
