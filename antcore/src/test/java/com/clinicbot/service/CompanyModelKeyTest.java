package com.clinicbot.service;

import com.clinicbot.config.AnthropicProperties;
import com.clinicbot.config.AppProperties;
import com.clinicbot.config.DeepSeekProperties;
import com.clinicbot.config.GeminiProperties;
import com.clinicbot.config.LlamaProperties;
import com.clinicbot.config.OpenAiProperties;
import com.clinicbot.config.QwenProperties;
import com.clinicbot.domain.CompanyModelKey;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyModelKeyRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CompanyModelKeyTest {

    private static final String SECRET = "sk-company-secret-value";

    @Test
    void maskKeepsOnlyTheLastFourCharacters() {
        assertEquals("••••alue", CompanyModelKeyService.mask(SECRET));
        assertEquals("••••", CompanyModelKeyService.mask("abcd"));
        assertEquals("••••", CompanyModelKeyService.mask("abc"));
        assertEquals("", CompanyModelKeyService.mask("  "));
        assertEquals("", CompanyModelKeyService.mask(null));
        assertFalse(CompanyModelKeyService.isProvider("runway"));
        assertFalse(CompanyModelKeyService.isProvider("kling"));
        assertTrue(CompanyModelKeyService.isProvider("openai"));
        assertTrue(CompanyModelKeyService.isProvider("llama"));
    }

    @Test
    void aCompanyCannotReadAnotherCompanysKey() {
        CompanyModelKeyService keys = keys();
        keys.save(1L, "claude", SECRET);
        assertEquals(SECRET, keys.secret(1L, "claude"));
        assertEquals("", keys.secret(2L, "claude"));
        assertEquals("••••alue", keys.masked(1L, "claude"));
        assertEquals("", keys.masked(2L, "claude"));
        assertTrue(keys.has(1L, "claude"));
        assertFalse(keys.has(2L, "deepseek"));

        keys.clear(1L, "claude");
        assertEquals("", keys.secret(1L, "claude"));
        assertFalse(keys.has(1L, "claude"));
    }

    @Test
    void rejectedKeysAreNotStored() {
        CompanyModelKeyService keys = keys();
        assertThrows(IllegalArgumentException.class, () -> keys.save(1L, "runway", "sk-runway-not-wired"));
        assertThrows(IllegalArgumentException.class, () -> keys.save(1L, "kling", "sk-kling-not-wired"));
        assertThrows(IllegalArgumentException.class, () -> keys.save(1L, "claude", "short"));
        assertThrows(IllegalArgumentException.class, () -> keys.save(1L, "claude", "••••alue"));
        assertEquals("", keys.secret(1L, "claude"));
        assertEquals("", keys.secret(1L, "runway"));
    }

    @Test
    void companyKeyConnectsOnlyThatCompanyAndTheResponseHidesTheSecret() throws Exception {
        CompanyModelKeyService keys = keys();
        QwenProperties qwen = new QwenProperties();
        qwen.setApiKey("platform-qwen-key");
        qwen.setModel("qwen-plus");
        EngineStackService stack = stack(keys, false, qwen);

        stack.saveCompanyKey("acme", "claude", SECRET);
        // Saving a key does not flip the mode; explicit switch to BYOK activates it.
        Map<String, Object> saved = stack.switchMode("acme", "BYOK", "owner@test");
        String json = new ObjectMapper().writeValueAsString(saved);
        assertFalse(json.contains(SECRET));
        assertFalse(json.contains("platform-qwen-key"));
        assertEquals("••••alue", engine(saved, "claude").get("companyKey"));
        assertEquals(Boolean.TRUE, engine(saved, "claude").get("connected"));
        assertTrue(String.valueOf(engine(saved, "claude").get("note")).startsWith("Using this company's key."));

        Map<String, Object> hidden = stack.stack("acme", false);
        assertFalse(engine(hidden, "claude").containsKey("companyKey"));
        assertFalse(new ObjectMapper().writeValueAsString(hidden).contains(SECRET));

        Map<String, Object> other = stack.stack("other", true);
        assertEquals(Boolean.FALSE, engine(other, "claude").get("connected"));
        assertEquals("", engine(other, "claude").get("companyKey"));
        assertEquals(Boolean.TRUE, engine(other, "qwen").get("connected"));
        assertEquals("Live model qwen-plus", engine(other, "qwen").get("note"));
        assertEquals("", engine(other, "qwen").get("companyKey"));
        assertFalse(new ObjectMapper().writeValueAsString(other).contains(SECRET));
        assertFalse(new ObjectMapper().writeValueAsString(other).contains("platform-qwen-key"));

        stack.saveCompanyKey("acme", "llama", "company-llama-secret");
        assertEquals(Boolean.TRUE, engine(stack.stack("acme", true), "llama").get("connected"));
        assertEquals(Boolean.FALSE, engine(stack.stack("other", true), "llama").get("connected"));
        assertEquals(Boolean.FALSE, engine(stack.stack("acme", true), "runway").get("connected"));
        assertEquals(Boolean.FALSE, engine(stack.stack("acme", true), "kling").get("connected"));
        assertEquals(Boolean.FALSE, engine(stack.stack("acme", true), "seedance").get("connected"));

        stack.clearCompanyKey("acme", "claude");
        assertEquals(Boolean.FALSE, engine(stack.stack("acme", true), "claude").get("connected"));
        assertEquals("", engine(stack.stack("acme", true), "claude").get("companyKey"));
    }

    @Test
    void mockModeStillHidesAPlatformKeyButACompanyKeyConnectsThatCompany() {
        CompanyModelKeyService keys = keys();
        QwenProperties qwen = new QwenProperties();
        qwen.setApiKey("platform-qwen-key");
        qwen.setModel("qwen-plus");
        EngineStackService stack = stack(keys, true, qwen);

        assertEquals(Boolean.FALSE, engine(stack.stack("acme"), "qwen").get("connected"));
        assertEquals(Boolean.FALSE, engine(stack.stack("other"), "qwen").get("connected"));

        stack.saveCompanyKey("acme", "qwen", "company-qwen-secret");
        stack.switchMode("acme", "BYOK", "owner@test");
        Map<String, Object> mine = engine(stack.stack("acme", true), "qwen");
        assertEquals(Boolean.TRUE, mine.get("connected"));
        assertEquals("••••cret", mine.get("companyKey"));
        assertEquals(Boolean.FALSE, engine(stack.stack("other", true), "qwen").get("connected"));
    }

    @Test
    void eachChatProviderUsesThatCompanysKeyAndEmbeddingsStayPut() {
        String[] engines = {"openai", "claude", "gemini", "deepseek", "qwen", "llama"};
        for (String engineId : engines) {
            CompanyModelKeyService keys = keys();
            String secret = "company-" + engineId + "-secret";
            keys.save(5L, engineId, secret);
            EngineStackService stack = mock(EngineStackService.class);
            when(stack.completionEngine(any(Tenant.class))).thenReturn(engineId);
            OpenAiClientService openai = mock(OpenAiClientService.class);
            AnthropicClientService anthropic = mock(AnthropicClientService.class);
            GeminiClientService gemini = mock(GeminiClientService.class);
            DeepSeekClientService deepseek = mock(DeepSeekClientService.class);
            LlamaClientService llama = mock(LlamaClientService.class);
            QwenClientService qwen = mock(QwenClientService.class);
            OpenAiClientService.LlmResult ok = new OpenAiClientService.LlmResult("ok", 1);
            OpenAiClientService.LlmResult platform = new OpenAiClientService.LlmResult("platform", 1);
            when(openai.chat(anyString(), anyString(), anyString())).thenReturn(ok);
            when(anthropic.chat(anyString(), anyString(), anyString())).thenReturn(ok);
            when(gemini.chat(anyString(), anyString(), anyString())).thenReturn(ok);
            when(deepseek.chat(anyString(), anyString(), anyString())).thenReturn(ok);
            when(qwen.chat(anyString(), anyString(), anyString())).thenReturn(ok);
            when(llama.chat(anyString(), anyString(), anyString())).thenReturn(ok);
            when(openai.chat(anyString(), anyString())).thenReturn(platform);
            when(anthropic.chat(anyString(), anyString())).thenReturn(platform);
            when(gemini.chat(anyString(), anyString())).thenReturn(platform);
            when(deepseek.chat(anyString(), anyString())).thenReturn(platform);
            when(qwen.chat(anyString(), anyString())).thenReturn(platform);
            when(llama.chat(anyString(), anyString())).thenReturn(platform);

            LlmChatService chat = new LlmChatService(stack, openai, anthropic, gemini, deepseek, llama, qwen, keys);
            Tenant mine = new Tenant();
            mine.setId(5L);
            mine.setLlmMode(com.clinicbot.domain.LlmMode.BYOK);
            Tenant other = new Tenant();
            other.setId(8L);
            assertEquals("ok", chat.chat(mine, "system", "user").getContent());
            assertEquals("platform", chat.chat(other, "system", "user").getContent());
            verify(openai, never()).embed(anyString());
            if ("openai".equals(engineId)) {
                verify(openai).chat("system", "user", secret);
                verify(openai).chat("system", "user");
                verify(anthropic, never()).chat(anyString(), anyString(), anyString());
            } else if ("claude".equals(engineId)) {
                verify(anthropic).chat("system", "user", secret);
                verify(anthropic).chat("system", "user");
                verify(openai, never()).chat(anyString(), anyString());
            } else if ("gemini".equals(engineId)) {
                verify(gemini).chat("system", "user", secret);
                verify(gemini).chat("system", "user");
            } else if ("deepseek".equals(engineId)) {
                verify(deepseek).chat("system", "user", secret);
                verify(deepseek).chat("system", "user");
            } else if ("qwen".equals(engineId)) {
                verify(qwen).chat("system", "user", secret);
                verify(qwen).chat("system", "user");
            } else if ("llama".equals(engineId)) {
                verify(llama).chat("system", "user", secret);
                verify(llama).chat("system", "user");
            }
        }
    }

    @Test
    void openAiChatSendsTheCompanyKeyAndEmbeddingsKeepThePlatformKey() {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        OpenAiProperties props = new OpenAiProperties();
        props.setApiKey("platform-openai-key");
        props.setBaseUrl("https://api.openai.com/v1");
        props.setChatModel("gpt-4o-mini");
        props.setEmbedModel("text-embedding-3-small");
        AppProperties app = new AppProperties();
        app.getMockAi().setEnabled(false);
        OpenAiClientService client = new OpenAiClientService(rest, props, app);

        OpenAiClientService.LlmResult result = client.chat("Be brief.", "Hello", "sk-company-openai");
        assertFalse(result.isError());
        assertEquals("https://api.openai.com/v1/chat/completions", rest.url);
        assertEquals("Bearer sk-company-openai", rest.entity.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        assertFalse(String.valueOf(rest.entity.getBody()).contains("sk-company-openai"));
        assertFalse(String.valueOf(rest.entity.getBody()).contains("platform-openai-key"));

        client.embed("hello knowledge");
        assertEquals("https://api.openai.com/v1/embeddings", rest.url);
        assertEquals("Bearer platform-openai-key", rest.entity.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        assertFalse(rest.url.contains("sk-company-openai"));
    }

    @Test
    void deepSeekChatSendsTheCompanyKeyInsteadOfThePlatformKey() {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        DeepSeekProperties props = new DeepSeekProperties();
        props.setApiKey("platform-deepseek-key");
        props.setModel("deepseek-chat");
        DeepSeekClientService client = new DeepSeekClientService(rest, props);

        OpenAiClientService.LlmResult result = client.chat("system", "user", "company-deepseek-secret");
        assertFalse(result.isError());
        assertEquals("https://api.deepseek.com/chat/completions", rest.url);
        assertEquals("Bearer company-deepseek-secret", rest.entity.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        assertFalse(rest.entity.getHeaders().getFirst(HttpHeaders.AUTHORIZATION).contains("platform-deepseek-key"));
    }

    @Test
    void profileChatUsesTheCompanyOpenAiKeyWhenOneIsSaved() {
        OpenAiClientService openai = mock(OpenAiClientService.class);
        when(openai.provider()).thenReturn("MOCK");
        when(openai.chat(anyString(), eq("my name is Aina and I need help"), eq("sk-company-openai")))
                .thenReturn(new OpenAiClientService.LlmResult("{\"name\":\"Aina\"}", 2));
        CompanyModelKeyService keys = keys();
        keys.save(3L, "openai", "sk-company-openai");
        CustomerProfileExtractor extractor = new CustomerProfileExtractor(openai, keys);
        Tenant mine = new Tenant();
        mine.setId(3L);
        mine.setLlmMode(com.clinicbot.domain.LlmMode.BYOK);
        assertEquals("Aina", extractor.extract(mine, "my name is Aina and I need help").get("name"));
        verify(openai).chat(anyString(), eq("my name is Aina and I need help"), eq("sk-company-openai"));
        verify(openai, never()).chat(anyString(), anyString());
        verify(openai, never()).embed(anyString());

        OpenAiClientService plain = mock(OpenAiClientService.class);
        when(plain.provider()).thenReturn("MOCK");
        CustomerProfileExtractor fallback = new CustomerProfileExtractor(plain, keys);
        Tenant other = new Tenant();
        other.setId(4L);
        fallback.extract(other, "my name is Aina and I need help");
        verify(plain, never()).chat(anyString(), anyString());
        verify(plain, never()).chat(anyString(), anyString(), anyString());
    }

    private static CompanyModelKeyService keys() {
        final Map<String, CompanyModelKey> rows = new HashMap<String, CompanyModelKey>();
        CompanyModelKeyRepository repo = mock(CompanyModelKeyRepository.class);
        when(repo.findByTenantIdAndProvider(anyLong(), anyString())).thenAnswer(invocation -> {
            Long id = (Long) invocation.getArgument(0);
            String provider = (String) invocation.getArgument(1);
            CompanyModelKey row = rows.get(id + ":" + provider);
            if (row == null) {
                return Optional.empty();
            }
            return Optional.of(row);
        });
        when(repo.save(any(CompanyModelKey.class))).thenAnswer(invocation -> {
            CompanyModelKey row = (CompanyModelKey) invocation.getArgument(0);
            rows.put(row.getTenantId() + ":" + row.getProvider(), row);
            return row;
        });
        doAnswer(invocation -> {
            CompanyModelKey row = (CompanyModelKey) invocation.getArgument(0);
            rows.remove(row.getTenantId() + ":" + row.getProvider());
            return null;
        }).when(repo).delete(any(CompanyModelKey.class));
        return new CompanyModelKeyService(repo, new ModelKeyCrypto("test-encryption-secret-123", ""));
    }

    private static EngineStackService stack(CompanyModelKeyService keys, boolean mockOn, QwenProperties qwen) {
        TenantService tenants = mock(TenantService.class);
        when(tenants.requireByCode("acme")).thenReturn(company("acme", 1L));
        when(tenants.requireByCode("other")).thenReturn(company("other", 2L));
        OpenAiClientService openai = mock(OpenAiClientService.class);
        when(openai.provider()).thenReturn("OPENAI");
        AppProperties app = new AppProperties();
        app.getMockAi().setEnabled(mockOn);
        return new EngineStackService(mock(TenantRepository.class), tenants, openai, new OpenAiProperties(),
                new ObjectMapper(), app, new AnthropicProperties(), new GeminiProperties(),
                new DeepSeekProperties(), new LlamaProperties(), qwen, keys);
    }

    private static Tenant company(String code, long id) {
        Tenant tenant = new Tenant();
        tenant.setId(Long.valueOf(id));
        tenant.setCode(code);
        tenant.setEngineStack("{\"brain\":\"openai\",\"chat\":\"openai\"}");
        return tenant;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> engine(Map<String, Object> view, String id) {
        List<Map<String, Object>> engines = (List<Map<String, Object>>) view.get("engines");
        for (Map<String, Object> engine : engines) {
            if (id.equals(engine.get("id"))) {
                return engine;
            }
        }
        throw new AssertionError("missing engine " + id);
    }

    private static final class CapturingRestTemplate extends RestTemplate {
        private String url;
        private HttpEntity<?> entity;

        @Override
        public <T> ResponseEntity<T> exchange(String url, HttpMethod method, HttpEntity<?> requestEntity,
                                              Class<T> responseType, Object... uriVariables) {
            return captured(url, requestEntity, responseType);
        }

        private <T> ResponseEntity<T> captured(String url, HttpEntity<?> requestEntity, Class<T> responseType) {
            this.url = url;
            this.entity = requestEntity;
            String json;
            if (url != null && url.contains("embeddings")) {
                json = "{\"data\":[{\"embedding\":[0.1,0.2]}]}";
            } else {
                json = "{\"choices\":[{\"message\":{\"content\":\"Pine clinic hours are 9 to 6.\"}}],"
                        + "\"usage\":{\"total_tokens\":12}}";
            }
            return new ResponseEntity<T>(responseType.cast(json), HttpStatus.OK);
        }
    }
}
