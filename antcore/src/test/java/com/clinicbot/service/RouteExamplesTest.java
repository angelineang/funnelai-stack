package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouteExamplesTest {

    private static final float[] PRICE = {1f, 0f, 0f};
    private static final float[] NEAR_PRICE = {0.95f, 0.2f, 0f};
    private static final float[] PARKING = {0f, 1f, 0f};

    @Test
    void countsOnlyCloseQuestionsOfTheSameIndustry() {
        RouteExamples examples = new RouteExamples();
        examples.put(1L, "healthcare", "claude", true, PRICE);
        examples.put(2L, "healthcare", "claude", false, NEAR_PRICE);
        examples.put(3L, "healthcare", "openai", true, PARKING);
        examples.put(4L, "fnb", "claude", false, PRICE);

        Map<String, int[]> similar = examples.similar("Healthcare", PRICE);
        assertEquals(1, similar.size());
        assertEquals(1, similar.get("claude")[0]);
        assertEquals(1, similar.get("claude")[1]);
        assertNull(similar.get("openai"));
    }

    @Test
    void aChangedThumbReplacesTheExampleAndAClearedThumbRemovesIt() {
        RouteExamples examples = new RouteExamples();
        examples.put(1L, "healthcare", "claude", true, PRICE);
        examples.put(1L, "healthcare", "claude", false, PRICE);
        assertEquals(1, examples.size());
        assertEquals(0, examples.similar("healthcare", PRICE).get("claude")[0]);
        assertEquals(1, examples.similar("healthcare", PRICE).get("claude")[1]);

        examples.remove(1L);
        assertTrue(examples.similar("healthcare", PRICE).isEmpty());
    }

    @Test
    void vectorsOfAnotherLengthNeverMatch() {
        RouteExamples examples = new RouteExamples();
        examples.put(1L, "healthcare", "claude", true, new float[] {1f, 0f});
        examples.put(2L, "healthcare", "claude", true, new float[0]);
        assertEquals(1, examples.size());
        assertTrue(examples.similar("healthcare", PRICE).isEmpty());
        assertTrue(examples.similar("healthcare", null).isEmpty());
    }

    @Test
    void onlyTheNewestExamplesAreKept() {
        RouteExamples examples = new RouteExamples();
        examples.put(0L, "healthcare", "claude", false, PRICE);
        for (int i = 1; i <= RouteExamples.MAX_KEPT; i++) {
            examples.put(i, "healthcare", "openai", true, PARKING);
        }
        assertEquals(RouteExamples.MAX_KEPT, examples.size());
        assertTrue(examples.similar("healthcare", PRICE).isEmpty());
        assertEquals(RouteExamples.MAX_KEPT, examples.similar("healthcare", PARKING).get("openai")[0]);
    }
}
