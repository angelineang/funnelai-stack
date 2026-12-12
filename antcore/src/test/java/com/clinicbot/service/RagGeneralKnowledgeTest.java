package com.clinicbot.service;

import org.junit.jupiter.api.Test;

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
    }
}
