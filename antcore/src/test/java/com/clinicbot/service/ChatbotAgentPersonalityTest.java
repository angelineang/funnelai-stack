package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatbotAgentPersonalityTest {

    @Test
    void joinsSelectedStylesInCatalogOrder() {
        String line = ChatbotAgentService.personalityLine("brief,calm,pleasing");
        assertTrue(line.indexOf("Calm & Trustworthy") < line.indexOf("Short and simple"));
        assertTrue(line.indexOf("Short and simple") < line.indexOf("Eager to please"));
    }

    @Test
    void keepsASingleKnownStyle() {
        String line = ChatbotAgentService.personalityLine("professional");
        assertTrue(line.startsWith("Professional & Direct"));
        assertTrue(ChatbotAgentService.briefTone("brief,pleasing"));
    }

    @Test
    void leavesUnknownTextAlone() {
        assertEquals("Warm and helpful.", ChatbotAgentService.personalityLine(""));
        assertEquals("Custom voice", ChatbotAgentService.personalityLine("Custom voice"));
    }
}
