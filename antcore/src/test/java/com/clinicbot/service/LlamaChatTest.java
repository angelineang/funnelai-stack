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
import com.clinicbot.service.TenantService;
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

class LlamaChatTest {

    private static final String BASE_URL = "https://openrouter.ai/api/v1/chat/completions";
    private Tenant tenant;

    private EngineStackService stackWithLlama(String apiKey, boolean mockAi) {
        tenant = new Tenant();
        tenant.setCode("demo");
        tenant.setEngineStack("{\"chat\":\"openai\",\"brain\":\"openai\"}");
        TenantService tenantService = mock(TenantService.class);
        when(tenantService.requireByCode("demo")).thenReturn(tenant);
        OpenAiClientService openai = mock(OpenAiClientService.class);
        when(openai.provider()).thenReturn("OPENAI");
        AppProperties app = new AppProperties();
        app.getMockAi().setEnabled(mockAi);
        LlamaProperties llama = new LlamaProperties();
        llama.setApiKey(apiKey);
        llama.setModel("meta-llama/llama-3.3-70b-instruct");
        return new EngineStackService(mock(TenantRepository.class), tenantService, openai, new OpenAiProperties(),
                new ObjectMapper(), app, new AnthropicProperties(), new GeminiProperties(),
                new DeepSeekProperties(), llama, new QwenProperties());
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
    void brainLlamaWinsWhenChatStaysOnOpenAi() {
        EngineStackService stack = new EngineStackService(null, null, null, null, new ObjectMapper(), null, null, null, null, null, null);
        Tenant tenant = new Tenant();
        tenant.setEngineStack("{\"chat\":\"openai\",\"brain\":\"llama\"}");
        assertEquals("llama", stack.completionEngine(tenant));
    }

    @Test
    void liveKeyMarksLlamaConnectedAndAssignable() {
        EngineStackService stack = stackWithLlama("live-key", false);
        Map<String, Object> engine = engineNamed(stack.stack("demo"), "llama");
        assertEquals(Boolean.TRUE, engine.get("connected"));
        assertEquals("Live model meta-llama/llama-3.3-70b-instruct", engine.get("note"));
        assertEquals(Boolean.FALSE, engineNamed(stack.stack("demo"), "qwen").get("connected"));

        stack.assign("demo", "chat", "llama");
        assertEquals("llama", stack.completionEngine(tenant));
        assertEquals("meta-llama/llama-3.3-70b-instruct", tenant.getLlmModel());
    }

    @Test
    void mockAiKeepsLlamaDisconnected() {
        EngineStackService stack = stackWithLlama("live-key", true);
        Map<String, Object> engine = engineNamed(stack.stack("demo"), "llama");
        assertEquals(Boolean.FALSE, engine.get("connected"));
        assertEquals("Mock AI is on, so this engine stays disconnected.", engine.get("note"));
        try {
            stack.assign("demo", "brain", "llama");
        } catch (IllegalArgumentException ex) {
            assertEquals("That engine is not connected.", ex.getMessage());
            return;
        }
        throw new AssertionError("assign should reject a disconnected Llama engine");
    }

    @Test
    void llmChatRoutesLlamaAndDoesNotCallOpenAi() {
        EngineStackService stack = mock(EngineStackService.class);
        OpenAiClientService openai = mock(OpenAiClientService.class);
        AnthropicClientService anthropic = mock(AnthropicClientService.class);
        GeminiClientService gemini = mock(GeminiClientService.class);
        DeepSeekClientService deepseek = mock(DeepSeekClientService.class);
        LlamaClientService llama = mock(LlamaClientService.class);
        QwenClientService qwen = mock(QwenClientService.class);
        when(stack.completionEngine(any(Tenant.class))).thenReturn("llama");
        when(llama.chat("system", "user")).thenReturn(new OpenAiClientService.LlmResult("from llama", 4));

        LlmChatService chat = new LlmChatService(stack, openai, anthropic, gemini, deepseek, llama, qwen);
        OpenAiClientService.LlmResult result = chat.chat(new Tenant(), "system", "user");

        assertEquals("from llama", result.getContent());
        assertFalse(result.isError());
        verify(llama).chat("system", "user");
        verify(openai, never()).chat(anyString(), anyString());
        verify(anthropic, never()).chat(anyString(), anyString());
        verify(gemini, never()).chat(anyString(), anyString());
        verify(deepseek, never()).chat(anyString(), anyString());
        verify(qwen, never()).chat(anyString(), anyString());
    }

    @Test
    void httpErrorDoesNotFallBackToOpenAi() {
        EngineStackService stack = mock(EngineStackService.class);
        OpenAiClientService openai = mock(OpenAiClientService.class);
        LlamaClientService llama = mock(LlamaClientService.class);
        when(stack.completionEngine(any(Tenant.class))).thenReturn("llama");
        when(llama.chat("system", "user")).thenReturn(
                new OpenAiClientService.LlmResult("Llama chat failed: HTTP 401.", 0, true));

        LlmChatService chat = new LlmChatService(stack, openai, mock(AnthropicClientService.class),
                mock(GeminiClientService.class), mock(DeepSeekClientService.class), llama,
                mock(QwenClientService.class));
        OpenAiClientService.LlmResult result = chat.chat(new Tenant(), "system", "user");

        assertTrue(result.isError());
        assertEquals("Llama chat failed: HTTP 401.", result.getContent());
        verify(openai, never()).chat(anyString(), anyString());
    }

    @Test
    void requestUsesConfiguredBaseUrlBearerAndModel() throws Exception {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        LlamaProperties properties = new LlamaProperties();
        properties.setApiKey("unit-test-key");
        properties.setModel("meta-llama/llama-3.3-70b-instruct");
        properties.setBaseUrl(BASE_URL);
        properties.setMaxTokens(1024);
        LlamaClientService client = new LlamaClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("Be brief.", "What time do you open?");

        assertFalse(result.isError());
        assertEquals("Pine clinic hours are 9 to 6.", result.getContent());
        assertEquals(12, result.getTokens());
        assertEquals(BASE_URL, rest.url);
        assertEquals(HttpMethod.POST, rest.method);
        HttpHeaders headers = rest.entity.getHeaders();
        assertEquals("Bearer unit-test-key", headers.getFirst(HttpHeaders.AUTHORIZATION));
        assertEquals("application", headers.getContentType().getType());
        assertEquals("json", headers.getContentType().getSubtype());
        JsonNode body = new ObjectMapper().readTree((String) rest.entity.getBody());
        assertEquals("meta-llama/llama-3.3-70b-instruct", body.path("model").asText());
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
    void missingKeyDoesNotCallTheNetwork() {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        LlamaProperties properties = new LlamaProperties();
        properties.setApiKey("  ");
        LlamaClientService client = new LlamaClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("system", "user");

        assertTrue(result.isError());
        assertEquals("Llama chat failed: LLAMA_API_KEY is missing.", result.getContent());
        assertNull(rest.url);
    }

    @Test
    void missingModelDoesNotCallTheNetwork() {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        LlamaProperties properties = new LlamaProperties();
        properties.setApiKey("unit-test-key");
        properties.setModel("  ");
        LlamaClientService client = new LlamaClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("system", "user");

        assertTrue(result.isError());
        assertEquals("Llama chat failed: model is not set.", result.getContent());
        assertNull(rest.url);
    }

    @Test
    void httpErrorIsAFailedResult() {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        rest.toThrow = new HttpClientErrorException(HttpStatus.UNAUTHORIZED);
        LlamaProperties properties = new LlamaProperties();
        properties.setApiKey("unit-test-key");
        properties.setModel("meta-llama/llama-3.3-70b-instruct");
        properties.setBaseUrl("https://api.groq.com/openai/v1/chat/completions");
        LlamaClientService client = new LlamaClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("system", "user");

        assertTrue(result.isError());
        assertEquals("Llama chat failed: HTTP 401.", result.getContent());
        assertEquals(0, result.getTokens());
        assertEquals("https://api.groq.com/openai/v1/chat/completions", rest.url);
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
