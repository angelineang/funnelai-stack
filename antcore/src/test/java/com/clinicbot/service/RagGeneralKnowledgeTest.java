package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RagGeneralKnowledgeTest {

    @Test
    void whatIsAndDifferenceAllowGeneralLlmWhenKbEmpty() {
        assertTrue(RagService.allowsGeneralKnowledgeAnswer("What is Rejuran HB?"));
        assertTrue(RagService.allowsGeneralKnowledgeAnswer("Can u tell me the difference?"));
        assertTrue(RagService.allowsGeneralKnowledgeAnswer("How does Halo laser work?"));
    }

    @Test
    void priceAsksDoNotAllowInventedGeneralAnswers() {
        assertFalse(RagService.allowsGeneralKnowledgeAnswer("How much is Rejuran?"));
        assertFalse(RagService.allowsGeneralKnowledgeAnswer("Rejuran price?"));
        assertFalse(RagService.allowsGeneralKnowledgeAnswer("How much is dark spot treatment?"));
        assertEquals("", RagService.concernSearchQuery("How much is dark spot laser?"));
    }

    @Test
    void darkSpotIsAConcernAndSearchesThePigmentationMenu() {
        assertTrue(RagService.allowsGeneralKnowledgeAnswer("I have dark spot"));
        assertEquals("pigmentation sun spots freckles brightening laser",
                RagService.concernSearchQuery("I have dark spot"));
        assertEquals("acne laser acne marks chemical peel",
                RagService.concernSearchQuery("I have acne"));
    }
}
