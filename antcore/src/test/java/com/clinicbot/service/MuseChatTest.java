package com.clinicbot.service;

import com.clinicbot.config.MetaModelProperties;
import com.clinicbot.domain.Tenant;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MuseChatTest {

    @Test
    void sparkUsesMetaModelApiWithPlatformKey() throws Exception {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        MetaModelProperties properties = new MetaModelProperties();
        properties.setApiKey("unit-test-key");
        MuseClientService client = new MuseClientService(rest, properties);

        OpenAiClientService.LlmResult result =
                client.chat("muse-spark", "Be brief.", "Opening hours?", "", "");

        assertFalse(result.isError());
        assertEquals("https://api.meta.ai/v1/chat/completions", rest.url);
        assertEquals("Bearer unit-test-key", rest.entity.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        JsonNode body = new ObjectMapper().readTree((String) rest.entity.getBody());
        assertEquals("muse-spark-1.3", body.path("model").asText());
        assertFalse(body.toString().contains("unit-test-key"));
    }

    @Test
    void emberByokKeyAndModelOverrideWin() throws Exception {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        MetaModelProperties properties = new MetaModelProperties();
        properties.setApiKey("platform-key");
        MuseClientService client = new MuseClientService(rest, properties);

        client.chat("muse-ember", "sys", "hi", "company-key", "muse-ember-1.0");

        assertEquals("Bearer company-key", rest.entity.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        JsonNode body = new ObjectMapper().readTree((String) rest.entity.getBody());
        assertEquals("muse-ember-1.0", body.path("model").asText());
    }

    @Test
    void missingKeyDoesNotCallNetwork() {
        CapturingRestTemplate rest = new CapturingRestTemplate();
        MuseClientService client = new MuseClientService(rest, new MetaModelProperties());

        OpenAiClientService.LlmResult result = client.chat("muse-ember", "sys", "hi", "", "");

        assertTrue(result.isError());
        assertEquals("Muse Ember chat failed: MODEL_API_KEY is missing.", result.getContent());
        assertNull(rest.url);
    }

    @Test
    void providersRegisteredForByokAndPlatformPool() {
        assertTrue(CompanyModelKeyService.isProvider("muse-spark"));
        assertTrue(CompanyModelKeyService.isProvider("muse-ember"));
        assertTrue(ModelRuleEngine.PLATFORM_MODELS.contains("muse-spark"));
        assertTrue(ModelRuleEngine.PLATFORM_MODELS.contains("muse-ember"));
    }

    @Test
    void hyphenatedRoutingPreferenceParses() {
        Tenant tenant = new Tenant();
        tenant.setRoutingPrefs("{\"GENERAL\":\"muse-ember\",\"TECHNICAL\":\"muse-spark\"}");
        assertEquals("muse-ember", LlmChatService.routingPreference(tenant, "GENERAL"));
        assertEquals("muse-spark", LlmChatService.routingPreference(tenant, "TECHNICAL"));
    }

    private static final class CapturingRestTemplate extends RestTemplate {
        private String url;
        private HttpEntity<?> entity;

        @Override
        public <T> ResponseEntity<T> exchange(String url, HttpMethod method, HttpEntity<?> requestEntity,
                                              Class<T> responseType, Object... uriVariables) {
            this.url = url;
            this.entity = requestEntity;
            String json = "{\"choices\":[{\"message\":{\"content\":\"9 to 6.\"}}],"
                    + "\"usage\":{\"total_tokens\":7}}";
            return new ResponseEntity<T>(responseType.cast(json), HttpStatus.OK);
        }
    }
}
