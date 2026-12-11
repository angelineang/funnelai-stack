package com.clinicbot.service;

import com.clinicbot.util.VectorUtils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SemanticGreetingServiceTest {

    @Test
    void shortHeuristicHasNoPhraseList() {
        assertTrue(SemanticGreetingService.shortHeuristic("Halo"));
        assertTrue(SemanticGreetingService.shortHeuristic("哈咯"));
        assertTrue(SemanticGreetingService.shortHeuristic("xyz"));
        assertFalse(SemanticGreetingService.shortHeuristic("What is Halo?"));
        assertFalse(SemanticGreetingService.shortHeuristic("Halo laser price"));
        assertFalse(SemanticGreetingService.shortHeuristic("call 012345"));
    }

    @Test
    void bestCosinePicksClosestPrototype() {
        float[] query = {1f, 0f, 0f};
        float[][] prototypes = {
                {0.9f, 0.1f, 0f},
                {0f, 1f, 0f}
        };
        double best = SemanticGreetingService.bestCosine(query, prototypes);
        assertTrue(best > 0.9d);
        assertTrue(best > VectorUtils.cosineSimilarity(query, prototypes[1]));
    }
}
