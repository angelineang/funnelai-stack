package com.clinicbot.service;

import com.clinicbot.service.impl.RagServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RagPromptTest {

    @Test
    void eachChunkCarriesTheDocumentTitleAndStoredSource() {
        RagPassage passage = new RagPassage();
        passage.setTitle("Price list");
        passage.setSource("prices.txt");
        passage.setContent("Botox from RM200");

        String prompt = RagServiceImpl.buildUserPrompt(Collections.singletonList(passage), "How much is Botox?");

        assertTrue(prompt.contains("Title: Price list"));
        assertTrue(prompt.contains("Source: prices.txt"));
        assertTrue(prompt.contains("Botox from RM200"));
    }

    @Test
    void aChunkWithoutAStoredSourceOmitsTheSourceLine() {
        RagPassage passage = new RagPassage();
        passage.setTitle("Hours");
        passage.setContent("Open 10 to 7.");

        String prompt = RagServiceImpl.buildUserPrompt(Collections.singletonList(passage), "When are you open?");

        assertTrue(prompt.contains("Title: Hours"));
        assertFalse(prompt.contains("Source:"));
        assertTrue(prompt.contains("Open 10 to 7."));
    }

    @Test
    void emptyKnowledgeKeepsTheEmptyContextMarker() {
        String prompt = RagServiceImpl.buildUserPrompt(Collections.<RagPassage>emptyList(), "What is Rejuran?");
        assertTrue(prompt.contains("(empty)"));
        assertTrue(prompt.contains("User: What is Rejuran?"));
    }
}
