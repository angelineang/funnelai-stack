package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AnthropicModelTest {

    @Test
    void retiredHaikuUsesTheCurrentAlias() {
        assertEquals(AnthropicClientService.LIVE_MODEL,
                AnthropicClientService.liveModel("claude-3-5-haiku-20241022"));
    }

    @Test
    void currentAliasStays() {
        assertEquals("claude-haiku-4-5", AnthropicClientService.liveModel("claude-haiku-4-5"));
        assertEquals("claude-sonnet-4-5", AnthropicClientService.liveModel("claude-sonnet-4-5"));
    }
}
