package com.clinicbot.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatbotPersonalitySchemaRunnerTest {

    @Test
    void widensOnlyAShorterVarchar() {
        assertTrue(ChatbotPersonalitySchemaRunner.needsWiden(Integer.valueOf(32)));
        assertFalse(ChatbotPersonalitySchemaRunner.needsWiden(Integer.valueOf(128)));
        assertFalse(ChatbotPersonalitySchemaRunner.needsWiden(null));
    }
}
