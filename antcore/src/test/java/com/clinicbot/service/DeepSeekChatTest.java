package com.clinicbot.service;

import com.clinicbot.config.DeepSeekProperties;
import com.clinicbot.domain.Tenant;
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

class DeepSeekChatTest {

    @Test
    void chatRoleDeepSeekWinsOverBrain() {
        EngineStackService stack = newStack();
        Tenant tenant = new Tenant();
        tenant.setEngineStack("{\"chat\":\"deepseek\",\"brain\":\"claude\"}");
        assertEquals("deepseek", stack.completionEngine(tenant));
    }

    @Test
    void brainDeepSeekWinsWhenChatStaysOnOpenAi() {
        EngineStackService stack = newStack();
        Tenant tenant = new Tenant();
        tenant.setEngineStack("{\"chat\":\"openai\",\"brain\":\"deepseek\"}");
        assertEquals("deepseek", stack.completionEngine(tenant));
    }

    @Test
    void blankChatUsesBrainDeepSeek() {
        EngineStackService stack = newStack();
        Tenant tenant = new Tenant();
        tenant.setEngineStack("{\"chat\":\"\",\"brain\":\"deepseek\"}");
        assertEquals("deepseek", stack.completionEngine(tenant));
    }

    @Test
    void chatGeminiStillWinsOverBrainDeepSeek() {
        EngineStackService stack = newStack();
        Tenant tenant = new Tenant();
        tenant.setEngineStack("{\"chat\":\"gemini\",\"brain\":\"deepseek\"}");
        assertEquals("gemini", stack.completionEngine(tenant));
    }

    @Test
    void otherChatEnginesStayUnchanged() {
        EngineStackService stack = newStack();
        Tenant tenant = new Tenant();
        tenant.setEngineStack("{\"chat\":\"qwen\",\"brain\":\"\"}");
        assertEquals("qwen", stack.completionEngine(tenant));
        tenant.setEngineStack("");
        assertEquals("openai", stack.completionEngine(tenant));
    }

    @Test
    void llmChatCallsDeepSeekAndNotOpenAi() {
        EngineStackService stack = mock(EngineStackService.class);
        OpenAiClientService openai = mock(OpenAiClientService.class);
        AnthropicClientService anthropic = mock(AnthropicClientService.class);
        GeminiClientService gemini = mock(GeminiClientService.class);
        DeepSeekClientService deepseek = mock(DeepSeekClientService.class);
        LlamaClientService llama = mock(LlamaClientService.class);
        QwenClientService qwen = mock(QwenClientService.class);
        when(stack.completionEngine(any(Tenant.class))).thenReturn("deepseek");
        when(deepseek.chat("system", "user")).thenReturn(new OpenAiClientService.LlmResult("from deepseek", 3));

        LlmChatService chat = new LlmChatService(stack, openai, anthropic, gemini, deepseek, llama, qwen);
        OpenAiClientService.LlmResult result = chat.chat(new Tenant(), "system", "user");

        assertEquals("from deepseek", result.getContent());
        assertFalse(result.isError());
        verify(deepseek).chat("system", "user");
        verify(openai, never()).chat(anyString(), anyString());
        verify(anthropic, never()).chat(anyString(), anyString());
        verify(gemini, never()).chat(anyString(), anyString());
        verify(llama, never()).chat(anyString(), anyString());
        verify(qwen, never()).chat(anyString(), anyString());
    }

    @Test
    void requestUsesOpenAiCompatibleChatCompletions() throws Exception {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        DeepSeekProperties properties = new DeepSeekProperties();
        properties.setApiKey("unit-test-key");
        properties.setModel("deepseek-chat");
        properties.setMaxTokens(1024);
        DeepSeekClientService client = new DeepSeekClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("Be brief.", "What time do you open?");

        assertFalse(result.isError());
        assertEquals("Pine clinic hours are 9 to 6.", result.getContent());
        assertEquals(12, result.getTokens());
        assertEquals("https://api.deepseek.com/chat/completions", rest.url);
        assertEquals(HttpMethod.POST, rest.method);
        HttpHeaders headers = rest.entity.getHeaders();
        assertEquals("Bearer unit-test-key", headers.getFirst(HttpHeaders.AUTHORIZATION));
        assertEquals("application", headers.getContentType().getType());
        assertEquals("json", headers.getContentType().getSubtype());
        JsonNode body = new ObjectMapper().readTree((String) rest.entity.getBody());
        assertEquals("deepseek-chat", body.path("model").asText());
        assertEquals(1024, body.path("max_tokens").asInt());
        assertEquals("system", body.path("messages").path(0).path("role").asText());
        assertEquals("Be brief.", body.path("messages").path(0).path("content").asText());
        assertEquals("user", body.path("messages").path(1).path("role").asText());
        assertEquals("What time do you open?", body.path("messages").path(1).path("content").asText());
        assertFalse(body.toString().contains("unit-test-key"));
        assertFalse(rest.url.contains("api.openai.com"));
    }

    @Test
    void missingKeyDoesNotCallTheNetwork() {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        DeepSeekProperties properties = new DeepSeekProperties();
        properties.setApiKey("  ");
        DeepSeekClientService client = new DeepSeekClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("system", "user");

        assertTrue(result.isError());
        assertEquals("DeepSeek chat failed: DEEPSEEK_API_KEY is missing.", result.getContent());
        assertNull(rest.url);
    }

    @Test
    void httpErrorIsAFailedResult() {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        rest.toThrow = new HttpClientErrorException(HttpStatus.UNAUTHORIZED);
        DeepSeekProperties properties = new DeepSeekProperties();
        properties.setApiKey("unit-test-key");
        properties.setModel("deepseek-chat");
        DeepSeekClientService client = new DeepSeekClientService(rest, properties);

        OpenAiClientService.LlmResult result = client.chat("system", "user");

        assertTrue(result.isError());
        assertEquals("DeepSeek chat failed: HTTP 401.", result.getContent());
        assertEquals(0, result.getTokens());
    }

    private static EngineStackService newStack() {
        return new EngineStackService(null, null, null, null, new ObjectMapper(), null, null, null, null, null, null);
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
