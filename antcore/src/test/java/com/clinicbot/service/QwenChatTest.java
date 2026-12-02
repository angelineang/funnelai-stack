package com.clinicbot.service;

import com.clinicbot.config.AnthropicProperties;
import com.clinicbot.config.AppProperties;
import com.clinicbot.config.DeepSeekProperties;
import com.clinicbot.config.GeminiProperties;
import com.clinicbot.config.LlamaProperties;
import com.clinicbot.config.OpenAiProperties;
import com.clinicbot.config.QwenProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QwenChatTest {

    private static final String INTL_URL =
            "https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions";
    private static final String CHINA_URL =
            "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions";

    private Tenant tenant;

    private EngineStackService stackWithQwen(String apiKey, boolean mockAi) {
        tenant = new Tenant();
        tenant.setCode("demo");
        tenant.setEngineStack("{\"chat\":\"openai\",\"brain\":\"openai\"}");
        TenantService tenantService = mock(TenantService.class);
        when(tenantService.requireByCode("demo")).thenReturn(tenant);
        OpenAiClientService openai = mock(OpenAiClientService.class);
        when(openai.provider()).thenReturn("OPENAI");
        AppProperties app = new AppProperties();
        app.getMockAi().setEnabled(mockAi);
        QwenProperties qwen = new QwenProperties();
        qwen.setApiKey(apiKey);
        qwen.setModel("qwen-plus");
        qwen.setBaseUrl(INTL_URL);
        return new EngineStackService(mock(TenantRepository.class), tenantService, openai, new OpenAiProperties(),
                new ObjectMapper(), app, new AnthropicProperties(), new GeminiProperties(),
                new DeepSeekProperties(), new LlamaProperties(), qwen);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> engineNamed(Map<String, Object> view, String id) {
        List<Map<String, Object>> engines = (List<Map<String, Object>>) view.get("engines");
        for (Map<String, Object> engine : engines) {
            if (id.equals(engine.get("id"))) {
                return engine;
            }
        }
        throw new AssertionError("missing engine " + id);
    }

    @Test
    void defaultsUseInternationalDashScopeAndQwenPlus() {
        QwenProperties properties = new QwenProperties();
        assertEquals("qwen-plus", properties.getModel());
        assertEquals(INTL_URL, properties.getBaseUrl());
        assertEquals(1024, properties.getMaxTokens());
    }

    @Test
    void brainQwenWinsWhenChatStaysOnOpenAi() {
        EngineStackService stack = new EngineStackService(
                null, null, null, null, new ObjectMapper(), null, null, null, null, null, null);
        Tenant row = new Tenant();
        row.setEngineStack("{\"chat\":\"openai\",\"brain\":\"qwen\"}");
        assertEquals("qwen", stack.completionEngine(row));
    }

    @Test
    void liveKeyMarksQwenConnectedAndAssignable() {
        EngineStackService stack = stackWithQwen("live-key", false);
        Map<String, Object> engine = engineNamed(stack.stack("demo"), "qwen");
        assertEquals(Boolean.TRUE, engine.get("connected"));
        assertEquals("Live model qwen-plus", engine.get("note"));

        stack.assign("demo", "chat", "qwen");
        assertEquals("qwen", stack.completionEngine(tenant));
        assertEquals("qwen-plus", tenant.getLlmModel());
    }

    @Test
    void missingKeyUsesTheDeepSeekDisconnectNote() {
        EngineStackService stack = stackWithQwen("  ", false);
        Map<String, Object> engine = engineNamed(stack.stack("demo"), "qwen");
        assertEquals(Boolean.FALSE, engine.get("connected"));
        assertEquals("The server key is missing.", engine.get("note"));
    }

    @Test
    void mockAiKeepsQwenDisconnected() {
        EngineStackService stack = stackWithQwen("live-key", true);
        Map<String, Object> engine = engineNamed(stack.stack("demo"), "qwen");
        assertEquals(Boolean.FALSE, engine.get("connected"));
        assertEquals("Mock AI is on, so this engine stays disconnected.", engine.get("note"));
        try {
            stack.assign("demo", "brain", "qwen");
        } catch (IllegalArgumentException ex) {
            assertEquals("That engine is not connected.", ex.getMessage());
            return;
        }
        throw new AssertionError("assign should reject a disconnected Qwen engine");
    }

    @Test
    void llmChatRoutesQwenAndDoesNotCallOpenAi() {
        EngineStackService stack = mock(EngineStackService.class);
        OpenAiClientService openai = mock(OpenAiClientService.class);
        AnthropicClientService anthropic = mock(AnthropicClientService.class);
        GeminiClientService gemini = mock(GeminiClientService.class);
        DeepSeekClientService deepseek = mock(DeepSeekClientService.class);
        LlamaClientService llama = mock(LlamaClientService.class);
        QwenClientService qwen = mock(QwenClientService.class);
        when(stack.completionEngine(any(Tenant.class))).thenReturn("qwen");
        when(qwen.chat("system", "user")).thenReturn(new OpenAiClientService.LlmResult("from qwen", 5));

        LlmChatService chat = new LlmChatService(stack, openai, anthropic, gemini, deepseek, llama, qwen);
        OpenAiClientService.LlmResult result = chat.chat(new Tenant(), "system", "user");

        assertEquals("from qwen", result.getContent());
        assertFalse(result.isError());
        verify(qwen).chat("system", "user");
        verify(openai, never()).chat(anyString(), anyString());
        verify(anthropic, never()).chat(anyString(), anyString());
        verify(gemini, never()).chat(anyString(), anyString());
        verify(deepseek, never()).chat(anyString(), anyString());
        verify(llama, never()).chat(anyString(), anyString());
    }

    @Test
    void httpErrorDoesNotFallBackToOpenAi() {
        EngineStackService stack = mock(EngineStackService.class);
        OpenAiClientService openai = mock(OpenAiClientService.class);
        QwenClientService qwen = mock(QwenClientService.class);
        when(stack.completionEngine(any(Tenant.class))).thenReturn("qwen");
        when(qwen.chat("system", "user")).thenReturn(
                new OpenAiClientService.LlmResult("Qwen chat failed: HTTP 401.", 0, true));

        LlmChatService chat = new LlmChatService(stack, openai, mock(AnthropicClientService.class),
                mock(GeminiClientService.class), mock(DeepSeekClientService.class),
                mock(LlamaClientService.class), qwen);
        OpenAiClientService.LlmResult result = chat.chat(new Tenant(), "system", "user");

        assertTrue(result.isError());
        assertEquals("Qwen chat failed: HTTP 401.", result.getContent());
        verify(openai, never()).chat(anyString(), anyString());
    }

    @Test
    void requestPostsToConfiguredBaseUrlWithBearerAndModel() throws Exception {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        QwenProperties properties = new QwenProperties();
        properties.setApiKey("unit-test-key");
        properties.setModel("qwen-plus");
        properties.setBaseUrl(INTL_URL);
        properties.setMaxTokens(1024);
        QwenClientService client = new QwenClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("Be brief.", "What time do you open?");

        assertFalse(result.isError());
        assertEquals("Pine clinic hours are 9 to 6.", result.getContent());
        assertEquals(12, result.getTokens());
        assertEquals(INTL_URL, rest.url);
        assertEquals(HttpMethod.POST, rest.method);
        HttpHeaders headers = rest.entity.getHeaders();
        assertEquals("Bearer unit-test-key", headers.getFirst(HttpHeaders.AUTHORIZATION));
        assertEquals("application", headers.getContentType().getType());
        assertEquals("json", headers.getContentType().getSubtype());
        JsonNode body = new ObjectMapper().readTree((String) rest.entity.getBody());
        assertEquals("qwen-plus", body.path("model").asText());
        assertEquals(1024, body.path("max_tokens").asInt());
        assertEquals("system", body.path("messages").path(0).path("role").asText());
        assertEquals("Be brief.", body.path("messages").path(0).path("content").asText());
        assertEquals("user", body.path("messages").path(1).path("role").asText());
        assertEquals("What time do you open?", body.path("messages").path(1).path("content").asText());
        assertFalse(body.toString().contains("unit-test-key"));
        assertFalse(rest.url.contains("api.openai.com"));
        assertFalse(rest.url.contains("api.deepseek.com"));
    }

    @Test
    void chinaDashScopeIsSelectableViaBaseUrl() throws Exception {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        QwenProperties properties = new QwenProperties();
        properties.setApiKey("unit-test-key");
        properties.setModel("qwen-plus");
        properties.setBaseUrl(CHINA_URL);
        QwenClientService client = new QwenClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("system", "user");

        assertFalse(result.isError());
        assertEquals(CHINA_URL, rest.url);
        assertFalse(rest.url.contains("dashscope-intl"));
    }

    @Test
    void missingKeyDoesNotCallTheNetwork() {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        QwenProperties properties = new QwenProperties();
        properties.setApiKey("  ");
        QwenClientService client = new QwenClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("system", "user");

        assertTrue(result.isError());
        assertEquals("Qwen chat failed: QWEN_API_KEY is missing.", result.getContent());
        assertNull(rest.url);
    }

    @Test
    void missingModelDoesNotCallTheNetwork() {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        QwenProperties properties = new QwenProperties();
        properties.setApiKey("unit-test-key");
        properties.setModel("  ");
        QwenClientService client = new QwenClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("system", "user");

        assertTrue(result.isError());
        assertEquals("Qwen chat failed: model is not set.", result.getContent());
        assertNull(rest.url);
    }

    @Test
    void httpErrorIsAFailedResult() {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        rest.toThrow = new HttpClientErrorException(HttpStatus.UNAUTHORIZED);
        QwenProperties properties = new QwenProperties();
        properties.setApiKey("unit-test-key");
        properties.setModel("qwen-plus");
        properties.setBaseUrl(CHINA_URL);
        QwenClientService client = new QwenClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("system", "user");

        assertTrue(result.isError());
        assertEquals("Qwen chat failed: HTTP 401.", result.getContent());
        assertEquals(0, result.getTokens());
        assertEquals(CHINA_URL, rest.url);
    }

    private static final class CapturingRestTemplate extends RestTemplate {
        private String url;
        private HttpMethod method;
        private HttpEntity<?> entity;
        private RuntimeException toThrow;

        @Override
        public <T> ResponseEntity<T> exchange(String url, HttpMethod method, HttpEntity<?> requestEntity,
                                              Class<T> responseType, Object... uriVariables) {
            this.url = url;
            this.method = method;
            this.entity = requestEntity;
            if (toThrow != null) {
                throw toThrow;
            }
            String json = "{\"choices\":[{\"message\":{\"content\":\"Pine clinic hours are 9 to 6.\"}}],"
                    + "\"usage\":{\"total_tokens\":12}}";
            return new ResponseEntity<T>(responseType.cast(json), HttpStatus.OK);
        }
    }
}
