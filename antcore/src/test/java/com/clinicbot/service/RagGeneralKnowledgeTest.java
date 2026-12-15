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
        assertFalse(RagService.allowsGeneralKnowledgeAnswer("How much is the set lunch?"));
    }

    @Test
    void aNeedIsAnsweredForAClinicOrARestaurant() {
        assertTrue(RagService.allowsGeneralKnowledgeAnswer("I have dark spot"));
        assertTrue(RagService.allowsGeneralKnowledgeAnswer("Do you have vegetarian options?"));
        assertFalse(RagService.allowsGeneralKnowledgeAnswer("Can I book a table tomorrow?"));
    }

    @Test
    void theReceptionistFollowsTheCompanyIndustry() {
        assertEquals("a restaurant or cafe", RagService.industryPhrase("fnb"));
        assertEquals("a healthcare practice", RagService.industryPhrase("healthcare"));
        assertEquals("a beauty business", RagService.industryPhrase("beauty"));
        assertEquals("a local business", RagService.industryPhrase("other"));
    }
}
