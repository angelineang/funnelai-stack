package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CompanyModelKey;
import com.clinicbot.domain.LlmMode;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyModelKeyRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** AI Engine 2-mode picker: Smart Routing (PLATFORM) vs BYOK, no Hybrid. */
class AiEngineModeTest {

    private static final String SECRET = "sk-company-secret-value";

    @Test
    void keysAreEncryptedAtRestAndPlaintextMigrates() {
        Map<String, CompanyModelKey> rows = new HashMap<String, CompanyModelKey>();
        CompanyModelKeyService keys = keys(rows, new ModelKeyCrypto("dedicated-secret-123456", ""));
        keys.save(1L, "openai", SECRET);
        CompanyModelKey stored = rows.get("1:openai");
        assertTrue(stored.getApiKey().startsWith("enc:v1:"));
        assertFalse(stored.getApiKey().contains(SECRET));
        assertEquals(SECRET, keys.secret(1L, "openai"));
        assertEquals("••••alue", keys.masked(1L, "openai"));

        // Legacy plaintext row encrypts in place on migration.
        CompanyModelKey legacy = new CompanyModelKey();
        legacy.setTenantId(2L);
        legacy.setProvider("claude");
        legacy.setApiKey(SECRET);
        rows.put("2:claude", legacy);
        assertEquals(1, keys.migratePlaintextKeys());
        assertTrue(legacy.getApiKey().startsWith("enc:v1:"));
        assertEquals(SECRET, keys.secret(2L, "claude"));
        assertEquals("••••alue", keys.masked(2L, "claude"));
    }

    @Test
    void fallbackDerivedKeysReEncryptWhenDedicatedKeyArrives() {
        Map<String, CompanyModelKey> rows = new HashMap<String, CompanyModelKey>();
        CompanyModelKeyService before = keys(rows, new ModelKeyCrypto("", "meta-app-secret-123456"));
        before.save(1L, "gemini", SECRET);
        assertTrue(rows.get("1:gemini").getApiKey().startsWith("enc:v0:"));

        CompanyModelKeyService after = keys(rows,
                new ModelKeyCrypto("dedicated-secret-123456", "meta-app-secret-123456"));
        assertEquals(SECRET, after.secret(1L, "gemini"));
        assertEquals(1, after.migratePlaintextKeys());
        assertTrue(rows.get("1:gemini").getApiKey().startsWith("enc:v1:"));
        assertEquals(SECRET, after.secret(1L, "gemini"));
    }

    @Test
    void smartRoutingIgnoresSavedKeysAndByokNeverFallsBackToPlatform() {
        Map<String, CompanyModelKey> rows = new HashMap<String, CompanyModelKey>();
        CompanyModelKeyService keys = keys(rows, new ModelKeyCrypto("dedicated-secret-123456", ""));
        keys.save(5L, "openai", SECRET);

        OpenAiClientService openai = mock(OpenAiClientService.class);
        when(openai.chat(anyString(), anyString()))
                .thenReturn(new OpenAiClientService.LlmResult("platform", 3));
        when(openai.chat(anyString(), anyString(), anyString()))
                .thenReturn(new OpenAiClientService.LlmResult("OpenAI chat failed: HTTP 401.", 0, true));
        LlmChatService chat = chat(openai, keys);

        Tenant smart = tenant(5L, LlmMode.PLATFORM);
        OpenAiClientService.LlmResult smartResult = chat.chat(smart, "system", "user", "openai");
        assertEquals("platform", smartResult.getContent());
        assertEquals("PLATFORM", smartResult.getKeySource());
        verify(openai, never()).chat(anyString(), anyString(), anyString());

        Tenant byok = tenant(5L, LlmMode.BYOK);
        OpenAiClientService.LlmResult byokResult = chat.chatRouted(
                byok, "system", "user", null, "hello there friend", null);
        assertTrue(byokResult.isError());
        assertEquals("BYOK", byokResult.getKeySource());
        // The 401 marked the key INVALID and excluded it from the pool.
        assertEquals(CompanyModelKeyService.STATUS_INVALID, keys.keyInfo(5L).get("openai").get("status"));
        assertTrue(keys.enabled(5L).isEmpty());
        assertEquals(Arrays.asList("openai"), keys.savedProviders(5L));

        // Empty BYOK pool: clear error, still no platform call.
        OpenAiClientService.LlmResult empty = chat.chatRouted(
                byok, "system", "user", null, "hello again friend", null);
        assertTrue(empty.isError());
        assertTrue(empty.getContent().contains("no valid company API key"));
    }

    @Test
    void keyTestClassifiesValidInvalidQuota() {
        Map<String, CompanyModelKey> rows = new HashMap<String, CompanyModelKey>();
        CompanyModelKeyService keys = keys(rows, new ModelKeyCrypto("dedicated-secret-123456", ""));
        keys.save(7L, "openai", SECRET);
        OpenAiClientService openai = mock(OpenAiClientService.class);
        LlmChatService chat = chat(openai, keys);
        Tenant tenant = tenant(7L, LlmMode.PLATFORM); // test works before switching

        when(openai.chat(anyString(), anyString(), anyString()))
                .thenReturn(new OpenAiClientService.LlmResult("OK", 1));
        assertEquals("VALID", chat.testCompanyKey(tenant, "openai").get("status"));

        when(openai.chat(anyString(), anyString(), anyString()))
                .thenReturn(new OpenAiClientService.LlmResult("OpenAI chat failed: HTTP 429.", 0, true));
        assertEquals("QUOTA", chat.testCompanyKey(tenant, "openai").get("status"));
        assertEquals("QUOTA", keys.keyInfo(7L).get("openai").get("status"));
        assertFalse(String.valueOf(keys.keyInfo(7L).get("openai").get("lastError")).contains(SECRET));
    }

    @Test
    void tokenUsageSplitsSmartVsByok() {
        ChatLog smart = logRow(100, "PLATFORM");
        ChatLog byok = logRow(50, "BYOK");
        ChatLog old = logRow(10, null);
        Map<String, Object> out = TokenUsageService.summarize(
                Arrays.asList(smart, byok, old), LocalDate.now(TokenUsageService.KL), 30, null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> split = (List<Map<String, Object>>) out.get("byKeySource");
        Map<String, Long> tokens = new HashMap<String, Long>();
        for (Map<String, Object> row : split) {
            tokens.put(String.valueOf(row.get("key")), ((Number) row.get("tokens")).longValue());
        }
        assertEquals(Long.valueOf(100), tokens.get("PLATFORM"));
        assertEquals(Long.valueOf(50), tokens.get("BYOK"));
        assertEquals(Long.valueOf(10), tokens.get("unknown"));
        @SuppressWarnings("unchecked")
        Map<String, Object> total = (Map<String, Object>) out.get("total");
        assertEquals(160L, ((Number) total.get("tokens")).longValue());
    }

    private static ChatLog logRow(int tokens, String keySource) {
        ChatLog row = new ChatLog();
        row.setTenantId(1L);
        row.setQuestion("q");
        row.setAnswer("a");
        row.setTokensUsed(tokens);
        row.setReplyModel("openai");
        row.setKeySource(keySource);
        row.setCreatedAt(java.time.Instant.now());
        return row;
    }

    private static Tenant tenant(long id, LlmMode mode) {
        Tenant tenant = new Tenant();
        tenant.setId(id);
        tenant.setLlmMode(mode);
        tenant.setLlmModeExplicit(true);
        return tenant;
    }

    private static LlmChatService chat(OpenAiClientService openai, CompanyModelKeyService keys) {
        return new LlmChatService(mock(EngineStackService.class), openai,
                mock(AnthropicClientService.class), mock(GeminiClientService.class),
                mock(DeepSeekClientService.class), mock(LlamaClientService.class),
                mock(QwenClientService.class), keys);
    }

    private static CompanyModelKeyService keys(final Map<String, CompanyModelKey> rows,
                                               ModelKeyCrypto crypto) {
        CompanyModelKeyRepository repo = mock(CompanyModelKeyRepository.class);
        when(repo.findByTenantIdAndProvider(anyLong(), anyString())).thenAnswer(invocation -> {
            CompanyModelKey row = rows.get(invocation.getArgument(0) + ":" + invocation.getArgument(1));
            return row == null ? Optional.empty() : Optional.of(row);
        });
        when(repo.save(any(CompanyModelKey.class))).thenAnswer(invocation -> {
            CompanyModelKey row = (CompanyModelKey) invocation.getArgument(0);
            rows.put(row.getTenantId() + ":" + row.getProvider(), row);
            return row;
        });
        when(repo.findAll()).thenAnswer(invocation ->
                new java.util.ArrayList<CompanyModelKey>(rows.values()));
        doAnswer(invocation -> {
            CompanyModelKey row = (CompanyModelKey) invocation.getArgument(0);
            rows.remove(row.getTenantId() + ":" + row.getProvider());
            return null;
        }).when(repo).delete(any(CompanyModelKey.class));
        return new CompanyModelKeyService(repo, crypto);
    }
}
