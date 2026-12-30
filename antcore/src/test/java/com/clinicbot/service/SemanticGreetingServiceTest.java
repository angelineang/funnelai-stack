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
    void greetingWithQuestionIsSubstantive() {
        assertFalse(SemanticGreetingService.hasSubstantiveContent("hi"));
        assertFalse(SemanticGreetingService.hasSubstantiveContent("hello doctor"));
        assertFalse(SemanticGreetingService.hasSubstantiveContent("你好"));
        assertTrue(SemanticGreetingService.hasSubstantiveContent("hi, how much is facial?"));
        assertTrue(SemanticGreetingService.hasSubstantiveContent("hello I want to book"));
        assertTrue(SemanticGreetingService.hasSubstantiveContent("你好，多少钱"));
        assertTrue(SemanticGreetingService.isExactPureGreeting("Good morning!"));
        assertFalse(SemanticGreetingService.isExactPureGreeting("good morning, price please"));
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
