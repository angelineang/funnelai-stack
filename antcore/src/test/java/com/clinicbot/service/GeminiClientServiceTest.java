package com.clinicbot.service;

import com.clinicbot.config.GeminiProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GeminiClientServiceTest {

    @Test
    void flashAsksForLowThinkingSoTheReplyReturns() {
        RestTemplate http = mock(RestTemplate.class);
        GeminiProperties properties = new GeminiProperties();
        properties.setApiKey("test-key");
        properties.setModel("gemini-3.8-flash");
        properties.setMaxTokens(1024);
        String json = "{\"candidates\":[{\"content\":{\"parts\":["
                + "{\"thought\":true,\"text\":\"hmm\"},{\"text\":\"We are in KL.\"}]}}],"
                + "\"usageMetadata\":{\"totalTokenCount\":4}}";
        when(http.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok(json));

        GeminiClientService client = new GeminiClientService(http, properties);
        OpenAiClientService.LlmResult result = client.chat("system", "where is the shop");

        assertEquals("We are in KL.", result.getContent());
        assertFalse(result.isError());
        org.mockito.ArgumentCaptor<HttpEntity> sent = org.mockito.ArgumentCaptor.forClass(HttpEntity.class);
        verify(http).exchange(
                eq("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent"),
                eq(HttpMethod.POST), sent.capture(), eq(String.class));
        String body = String.valueOf(sent.getValue().getBody());
        assertTrue(body.contains("\"thinkingLevel\":\"LOW\""));
        assertTrue(body.contains("\"maxOutputTokens\":2048"));
    }

    @Test
    void olderModelsDoNotSendThinkingLevel() {
        assertFalse(GeminiClientService.usesThinkingLevel("gemini-2.5-flash"));
        assertFalse(GeminiClientService.usesThinkingLevel("gemini-2.0-flash"));
        assertTrue(GeminiClientService.usesThinkingLevel("gemini-3.8-flash"));
        assertTrue(GeminiClientService.usesThinkingLevel("gemini-4-hydrogen"));
    }
}
