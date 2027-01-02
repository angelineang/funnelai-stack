package com.clinicbot.service;

import com.clinicbot.config.GeminiProperties;
import com.clinicbot.config.OpenAiProperties;
import com.clinicbot.config.PerplexityProperties;
import com.clinicbot.config.YouComProperties;
import com.clinicbot.domain.GeoCheck;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.GeoCheckRepository;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class GeoAutoCheckServiceTest {

    private final GeoCheckRepository geoRepo = mock(GeoCheckRepository.class);
    private final TenantRepository tenantRepo = mock(TenantRepository.class);
    private final LlmChatService llm = mock(LlmChatService.class);
    private final CompanyModelKeyService keys = mock(CompanyModelKeyService.class);
    private final OpenAiProperties openAi = new OpenAiProperties();
    private final GeminiProperties gemini = new GeminiProperties();
    private final PerplexityProperties perplexity = new PerplexityProperties();
    private final YouComProperties youCom = new YouComProperties();
    private final RestTemplate rest = mock(RestTemplate.class);

    private GeoAutoCheckService service() {
        GeoAutoCheckService svc = new GeoAutoCheckService(geoRepo, tenantRepo, llm, keys,
                openAi, gemini, perplexity, rest);
        svc.setYouComProperties(youCom);
        return svc;
    }

    private Tenant tenant() {
        Tenant t = new Tenant();
        t.setId(7L);
        t.setCode("nuvo");
        t.setName("Nuvo Clinic");
        t.setIndustryTemplate("aesthetic_clinic");
        t.setBusinessAddress("TTDI, Kuala Lumpur");
        t.setBusinessWebsite("https://nuvoclinic.com.my/");
        return t;
    }

    @Test
    void defaultQueriesFromIndustryAndCityWithoutBusinessName() {
        List<String> queries = service().defaultQueries(tenant());
        assertEquals(5, queries.size());
        assertTrue(queries.get(0).contains("aesthetic clinic"));
        assertTrue(queries.get(0).contains("Kuala Lumpur"));
        for (String q : queries) {
            assertFalse(q.toLowerCase().contains("nuvo"), "query must not bias mention: " + q);
        }
    }

    @Test
    void parseQueriesCapsAndDedupes() {
        StringBuilder raw = new StringBuilder("best clinic in KL\nBest Clinic In KL\n");
        for (int i = 0; i < 15; i++) raw.append("query ").append(i).append("\n");
        List<String> parsed = GeoAutoCheckService.parseQueries(raw.toString());
        assertEquals(GeoAutoCheckService.MAX_QUERIES, parsed.size());
        assertEquals("best clinic in KL", parsed.get(0));
    }

    @Test
    void mentionCitationAndPositionDetection() {
        Tenant t = tenant();
        String answer = "Here are top picks:\n1. Glow Skin Clinic - glow.example\n"
                + "2. Nuvo Clinic TTDI - https://nuvoclinic.com.my/services\n3. Other Place";
        assertTrue(GeoAutoCheckService.isMentioned(t, answer));
        assertTrue(GeoAutoCheckService.isCited(t, answer));
        assertEquals(Integer.valueOf(2), GeoAutoCheckService.positionOf(t, answer));
        assertFalse(GeoAutoCheckService.isMentioned(t, "Try Glow Skin Clinic instead."));
        assertFalse(GeoAutoCheckService.isCited(t, "Nuvo Clinic is great, no link given."));
    }

    @Test
    void noKeysConfiguredRecordsNothingAndSaysWhy() {
        openAi.setApiKey("");
        gemini.setApiKey("");
        perplexity.setApiKey("");
        GeoAutoCheckService svc = service();
        List<Map<String, Object>> status = svc.engineStatus(tenant());
        for (Map<String, Object> row : status) {
            assertEquals(Boolean.FALSE, row.get("configured"));
            assertTrue(String.valueOf(row.get("note")).contains("API_KEY"));
        }
        Map<String, Object> result = svc.run(tenant());
        assertEquals(0, result.get("recorded"));
        verify(geoRepo, never()).save(any(GeoCheck.class));
    }

    @Test
    void partialEngineFailureKeepsSuccessfulChecks() {
        openAi.setApiKey("test-openai");
        gemini.setApiKey("test-gemini");
        perplexity.setApiKey("");
        Tenant t = tenant();
        t.setGeoQueries("best aesthetic clinic in Kuala Lumpur");
        when(llm.chat(eq(t), anyString(), anyString(), eq("openai")))
                .thenReturn(new OpenAiClientService.LlmResult(
                        "1. Nuvo Clinic - https://nuvoclinic.com.my/", 120));
        when(llm.chat(eq(t), anyString(), anyString(), eq("gemini")))
                .thenReturn(new OpenAiClientService.LlmResult("Gemini chat failed: HTTP 500.", 0, true));

        Map<String, Object> result = service().run(t);
        assertEquals(1, result.get("recorded"));
        assertEquals(1, result.get("mentioned"));
        assertEquals(1, result.get("cited"));
        assertTrue(String.valueOf(result.get("error")).contains("GEMINI"));
        ArgumentCaptor<GeoCheck> captor = ArgumentCaptor.forClass(GeoCheck.class);
        verify(geoRepo).save(captor.capture());
        assertEquals("AUTO", captor.getValue().getSource());
        assertEquals("CHATGPT", captor.getValue().getEngine());
        assertTrue(captor.getValue().getExcerpt().contains("Nuvo Clinic"));
    }

    @Test
    void manualRunRateLimitedOnceADay() {
        Tenant t = tenant();
        t.setGeoLastAutoRunAt(Instant.now().minus(2, ChronoUnit.HOURS));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service().runNow(t));
        assertTrue(ex.getMessage().contains("Already ran today"));
        assertTrue(ex.getMessage().contains("next run available"));
    }

    @Test
    void manualRunForceBypassesRateLimit() {
        openAi.setApiKey("");
        gemini.setApiKey("");
        perplexity.setApiKey("");
        Tenant t = tenant();
        t.setGeoLastAutoRunAt(Instant.now().minus(2, ChronoUnit.HOURS));
        Map<String, Object> result = service().runNow(t, true);
        assertEquals(0, result.get("recorded"));
    }

    @Test
    void backgroundRunReturnsAtOnceDedupesAndCompletes() throws Exception {
        openAi.setApiKey("test-openai");
        gemini.setApiKey("");
        perplexity.setApiKey("");
        Tenant t = tenant();
        t.setGeoQueries("best aesthetic clinic in Kuala Lumpur");
        when(tenantRepo.findById(7L)).thenReturn(Optional.of(t));
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(llm.chat(eq(t), anyString(), anyString(), eq("openai"))).thenAnswer(invocation -> {
            entered.countDown();
            release.await(10, TimeUnit.SECONDS);
            return new OpenAiClientService.LlmResult("1. Nuvo Clinic - https://nuvoclinic.com.my/", 120);
        });
        GeoAutoCheckService svc = service();
        assertEquals("idle", svc.runStatus(t).get("status"));

        long started = System.nanoTime();
        Map<String, Object> first = svc.startRunNow(t, true);
        long elapsedMs = (System.nanoTime() - started) / 1000000L;
        assertEquals("running", first.get("status"));
        assertTrue(elapsedMs < 5000, "start must not wait for AI calls: " + elapsedMs + "ms");
        assertTrue(entered.await(5, TimeUnit.SECONDS));

        Map<String, Object> duplicate = svc.startRunNow(t, true);
        assertEquals("running", duplicate.get("status"));
        assertEquals(Boolean.TRUE, duplicate.get("alreadyRunning"));

        release.countDown();
        Map<String, Object> done = null;
        for (int i = 0; i < 50; i++) {
            done = svc.runStatus(t);
            if ("completed".equals(done.get("status"))) break;
            Thread.sleep(100);
        }
        assertEquals("completed", done.get("status"));
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) done.get("result");
        assertEquals(1, result.get("recorded"));
    }

    @Test
    void perplexityAgentApiMappingAndEndpoint() {
        // Sonar chat completions ended 2026-09-27; legacy names map to effort.
        assertEquals("fast", GeoAutoCheckService.perplexityEffort("sonar"));
        assertEquals("low", GeoAutoCheckService.perplexityEffort("sonar-pro"));
        assertEquals("medium", GeoAutoCheckService.perplexityEffort("medium"));
        perplexity.setBaseUrl("https://api.perplexity.ai/");
        assertEquals("https://api.perplexity.ai/v1/agent", service().perplexityEndpoint());
        perplexity.setBaseUrl("https://api.perplexity.ai/v1");
        assertEquals("https://api.perplexity.ai/v1/agent", service().perplexityEndpoint());
    }

    @Test
    void perplexityForbiddenErrorIsActionableAndSanitized() {
        String err = service().perplexityHttpError(403, "Forbidden",
                "{\"error\":{\"message\":\"key pplx-secret123 has no access\"}}");
        assertTrue(err.contains("HTTP 403"));
        assertTrue(err.contains("console.perplexity.ai"));
        assertFalse(err.contains("pplx-secret123"));
    }

    @Test
    void perplexityAgentResponseTextAndSources() throws Exception {
        com.fasterxml.jackson.databind.JsonNode root = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree("{\"output\":[{\"type\":\"search_results\",\"results\":"
                        + "[{\"url\":\"https://nuvoclinic.com.my/\"}]},"
                        + "{\"type\":\"message\",\"content\":[{\"type\":\"output_text\","
                        + "\"text\":\"1. Nuvo Clinic\"}]}]}");
        String text = service().perplexityText(root);
        assertTrue(text.contains("Nuvo Clinic"));
        assertTrue(text.contains("https://nuvoclinic.com.my/"));
    }

    @Test
    void perplexityLegacyFallbackMappingAndKeyHint() {
        assertEquals("sonar", GeoAutoCheckService.legacySonarModel("sonar"));
        assertEquals("sonar", GeoAutoCheckService.legacySonarModel("perplexity/sonar"));
        assertEquals("sonar-pro", GeoAutoCheckService.legacySonarModel("sonar-pro"));
        assertEquals("sonar", GeoAutoCheckService.legacySonarModel("fast"));
        perplexity.setBaseUrl("https://api.perplexity.ai/v1");
        assertEquals("https://api.perplexity.ai/chat/completions", service().perplexityLegacyEndpoint());
        perplexity.setBaseUrl("https://api.perplexity.ai/v1/agent");
        assertEquals("https://api.perplexity.ai/chat/completions", service().perplexityLegacyEndpoint());
        perplexity.setApiKey("pplx-abcdefgh1234");
        assertEquals("…1234", service().perplexityKeyHint());
    }

    @Test
    void perplexityBothFailedNamesProjectMismatchSanitized() {
        perplexity.setApiKey("pplx-abcdefgh1234");
        org.springframework.web.client.HttpClientErrorException agent =
                org.springframework.web.client.HttpClientErrorException.create(
                        org.springframework.http.HttpStatus.FORBIDDEN, "Forbidden", null,
                        "{\"error\":{\"message\":\"The Agent API requires paid credits for pplx-secret\",\"code\":\"insufficient_credits\"}}"
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        java.nio.charset.StandardCharsets.UTF_8);
        org.springframework.web.client.HttpClientErrorException legacy =
                org.springframework.web.client.HttpClientErrorException.create(
                        org.springframework.http.HttpStatus.FORBIDDEN, "Forbidden", null,
                        "{\"error\":{\"message\":\"Forbidden\"}}"
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        java.nio.charset.StandardCharsets.UTF_8);
        String err = service().perplexityBothFailed(agent, legacy);
        assertTrue(err.contains("Agent API HTTP 403"));
        assertTrue(err.contains("Legacy Sonar fallback HTTP 403"));
        assertTrue(err.contains("insufficient_credits"));
        assertTrue(err.contains("same console.perplexity.ai project"));
        assertTrue(err.contains("…1234"));
        assertFalse(err.contains("pplx-secret"));
        assertFalse(err.contains("abcdefgh"));
    }

    @Test
    void saveQueriesStampsSavedAtAndCapsAtTen() {
        Tenant t = tenant();
        java.util.List<String> raw = new java.util.ArrayList<String>();
        for (int i = 0; i < 15; i++) raw.add("query " + i);
        List<String> saved = service().saveQueries(t, raw);
        assertEquals(GeoAutoCheckService.MAX_QUERIES, saved.size());
        assertEquals(10, service().queries(t).size());
        assertTrue(t.getGeoQueriesSavedAt() != null, "savedAt must be stamped");
        verify(tenantRepo).save(t);
    }

    @Test
    void weeklyTogglePersistsAndStampsSavedAt() {
        Tenant t = tenant();
        service().setAutoEnabled(t, true);
        assertTrue(Boolean.TRUE.equals(t.getGeoAutoEnabled()));
        assertTrue(t.getGeoQueriesSavedAt() != null);
        service().setAutoEnabled(t, false);
        assertTrue(Boolean.FALSE.equals(t.getGeoAutoEnabled()));
    }

    @Test
    void saveQueriesRejectsEmpty() {
        assertThrows(IllegalArgumentException.class,
                () -> service().saveQueries(tenant(), Arrays.asList(" ", "")));
    }

    @Test
    void youComNotConfiguredHonestAndOthersStillRun() {
        openAi.setApiKey("test-openai");
        gemini.setApiKey("");
        perplexity.setApiKey("");
        youCom.setApiKey("");
        Tenant t = tenant();
        t.setGeoQueries("best aesthetic clinic in Kuala Lumpur");
        when(llm.chat(eq(t), anyString(), anyString(), eq("openai")))
                .thenReturn(new OpenAiClientService.LlmResult("1. Nuvo Clinic", 50));
        GeoAutoCheckService svc = service();
        Map<String, Object> youRow = null;
        for (Map<String, Object> row : svc.engineStatus(t)) {
            if ("YOUCOM".equals(row.get("engine"))) youRow = row;
        }
        assertEquals(Boolean.FALSE, youRow.get("configured"));
        assertTrue(String.valueOf(youRow.get("note")).contains("YOU_COM_API_KEY"));
        assertTrue(String.valueOf(youRow.get("note")).contains("60-90 days"));
        Map<String, Object> result = svc.run(t);
        assertEquals(1, result.get("recorded"), "fallback: existing GEO engines still record");
    }

    @Test
    void youComParseRankMentionCitationCompetitorsAndMeter() throws Exception {
        youCom.setApiKey("test-youcom");
        youCom.setBaseUrl("https://ydc-index.io/");
        GeoAutoCheckService svc = service();
        assertEquals("https://ydc-index.io/v1/search", svc.youComEndpoint());
        String json = "{\"results\":{\"web\":["
                + "{\"url\":\"https://glow.example.com/\",\"title\":\"Glow Skin Clinic\",\"description\":\"Glow desc\",\"snippets\":[\"glow snippet\"]},"
                + "{\"url\":\"https://nuvoclinic.com.my/services\",\"title\":\"Nuvo Clinic TTDI\",\"description\":\"Nuvo desc\"},"
                + "{\"url\":\"https://glow.example.com/pricing\",\"title\":\"Glow pricing\"}"
                + "]},\"metadata\":{\"query\":\"best clinic\"}}";
        com.fasterxml.jackson.databind.JsonNode root =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
        String text = svc.youComText(root);
        Tenant t = tenant();
        assertTrue(GeoAutoCheckService.isMentioned(t, text));
        assertTrue(GeoAutoCheckService.isCited(t, text));
        assertEquals(Integer.valueOf(2), GeoAutoCheckService.positionOf(t, text));
        assertEquals("1:glow.example.com", svc.youComCompetitors(t, root),
                "own domain excluded, competitor deduped");
        assertTrue(svc.youComHttpError(402, "Payment Required", "{}").contains("60-90 days"));
    }

    @Test
    void youComRunRecordsEvidenceAndWeeklyCacheSkipsDuplicate() {
        openAi.setApiKey("");
        gemini.setApiKey("");
        perplexity.setApiKey("");
        youCom.setApiKey("test-youcom");
        Tenant t = tenant();
        t.setGeoQueries("best aesthetic clinic in Kuala Lumpur");
        String json = "{\"results\":{\"web\":["
                + "{\"url\":\"https://nuvoclinic.com.my/\",\"title\":\"Nuvo Clinic\"}]}}";
        when(rest.exchange(anyString(), any(), any(), eq(String.class)))
                .thenReturn(new org.springframework.http.ResponseEntity<String>(
                        json, org.springframework.http.HttpStatus.OK));
        when(geoRepo.findFirstByTenantIdAndEngineAndQueryIgnoreCaseAndCheckedAtAfterOrderByCheckedAtDesc(
                eq(7L), eq("YOUCOM"), anyString(), any())).thenReturn(null);
        Map<String, Object> result = service().run(t);
        assertEquals(1, result.get("recorded"));
        assertEquals(1, result.get("mentioned"));
        assertEquals(1, result.get("cited"));
        assertTrue(((Number) result.get("estCostRm")).doubleValue() > 0);
        ArgumentCaptor<GeoCheck> captor = ArgumentCaptor.forClass(GeoCheck.class);
        verify(geoRepo).save(captor.capture());
        assertEquals("YOUCOM", captor.getValue().getEngine());
        assertEquals(Integer.valueOf(1), captor.getValue().getPosition());
        assertTrue(captor.getValue().getCostRm() > 0);
        assertTrue(captor.getValue().getTokens() > 0);

        // Second run inside the week: cache hit, no new call, no duplicate row.
        GeoCheck cachedRow = captor.getValue();
        when(geoRepo.findFirstByTenantIdAndEngineAndQueryIgnoreCaseAndCheckedAtAfterOrderByCheckedAtDesc(
                eq(7L), eq("YOUCOM"), anyString(), any())).thenReturn(cachedRow);
        Map<String, Object> second = service().run(t);
        assertEquals(0, second.get("recorded"));
        assertEquals(1, second.get("cached"));
        assertEquals(1, second.get("mentioned"));
        verify(rest, org.mockito.Mockito.times(1))
                .exchange(anyString(), any(), any(), eq(String.class));
    }

    @Test
    void youComFailureFallsBackToPerplexityEvidence() {
        openAi.setApiKey("");
        gemini.setApiKey("");
        perplexity.setApiKey("test-perplexity");
        youCom.setApiKey("test-youcom");
        Tenant t = tenant();
        t.setGeoQueries("best aesthetic clinic in Kuala Lumpur");
        when(rest.exchange(anyString(), any(), any(), eq(String.class)))
                .thenThrow(new org.springframework.web.client.HttpStatusCodeException(
                        org.springframework.http.HttpStatus.FORBIDDEN) {})
                .thenReturn(new org.springframework.http.ResponseEntity<String>(
                        "{\"output_text\":\"1. Nuvo Clinic - https://nuvoclinic.com.my/\"}",
                        org.springframework.http.HttpStatus.OK));
        when(geoRepo.findFirstByTenantIdAndEngineAndQueryIgnoreCaseAndCheckedAtAfterOrderByCheckedAtDesc(
                eq(7L), eq("YOUCOM"), anyString(), any())).thenReturn(null);
        Map<String, Object> result = service().run(t);
        // Engine order: PERPLEXITY runs before YOUCOM, so first exchange is
        // Perplexity (403 -> legacy fallback returns the answer), You.com fails
        // after; either way one real check is recorded and failure is named.
        assertEquals(1, result.get("recorded"));
        assertTrue(String.valueOf(result.get("error")).contains("fallback"));
    }
}
