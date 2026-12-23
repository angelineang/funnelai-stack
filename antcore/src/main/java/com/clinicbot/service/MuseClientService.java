package com.clinicbot.service;

import com.clinicbot.config.MetaModelProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

/**
 * Muse Spark / Muse Ember via Meta Model API (OpenAI-compatible chat
 * completions at api.meta.ai). One platform key (MODEL_API_KEY) serves both;
 * a company BYOK key replaces it for that call. Keys are never logged.
 */
@Service
public class MuseClientService {

    private static final Logger log = LoggerFactory.getLogger(MuseClientService.class);
    static final String CHAT_URL = "https://api.meta.ai/v1/chat/completions";
    public static final String SPARK = "muse-spark";
    public static final String EMBER = "muse-ember";

    private final RestTemplate restTemplate;
    private final MetaModelProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public MuseClientService(RestTemplate restTemplate, MetaModelProperties properties) {
        this.restTemplate = restTemplate;
        this.properties = properties;
    }

    public boolean hasPlatformKey() {
        return properties != null && properties.hasPlatformKey();
    }

    public static boolean isMuseProvider(String provider) {
        return SPARK.equals(provider) || EMBER.equals(provider);
    }

    public static String label(String provider) {
        return EMBER.equals(provider) ? "Muse Ember" : "Muse Spark";
    }

    /** companyKey blank = platform MODEL_API_KEY. modelOverride blank = env default for the tier. */
    public OpenAiClientService.LlmResult chat(String provider, String systemPrompt, String userPrompt,
                                              String companyKey, String modelOverride) {
        String name = label(provider);
        String key = hasText(companyKey) ? companyKey.trim()
                : (properties == null || properties.getApiKey() == null ? "" : properties.getApiKey().trim());
        if (!hasText(key)) {
            return failed(name + " chat failed: MODEL_API_KEY is missing.");
        }
        String model = hasText(modelOverride) ? modelOverride.trim()
                : (properties == null ? "" : trim(properties.modelFor(provider)));
        if (model.isEmpty()) {
            return failed(name + " chat failed: model is not set.");
        }
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("model", model);
            int maxTokens = properties != null && properties.getMaxTokens() > 0 ? properties.getMaxTokens() : 1024;
            body.put("max_tokens", maxTokens);
            ArrayNode messages = body.putArray("messages");
            if (hasText(systemPrompt)) {
                ObjectNode system = messages.addObject();
                system.put("role", "system");
                system.put("content", systemPrompt);
            }
            ObjectNode user = messages.addObject();
            user.put("role", "user");
            user.put("content", userPrompt == null ? "" : userPrompt);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(key);
            ResponseEntity<String> response = restTemplate.exchange(
                    CHAT_URL, HttpMethod.POST, new HttpEntity<String>(body.toString(), headers), String.class);
            JsonNode root = objectMapper.readTree(response.getBody());
            String text = root.path("choices").path(0).path("message").path("content").asText("");
            if (!hasText(text)) {
                return failed(name + " chat failed: the response had no text.");
            }
            int tokens = root.path("usage").path("total_tokens").asInt(0);
            return new OpenAiClientService.LlmResult(text, tokens);
        } catch (HttpStatusCodeException ex) {
            log.error("{} chat failed, HTTP {}", name, ex.getRawStatusCode());
            return failed(name + " chat failed: HTTP " + ex.getRawStatusCode() + ".");
        } catch (Exception ex) {
            log.error("{} chat failed: {}", name, ex.getClass().getSimpleName());
            return failed(name + " chat failed: the provider did not respond.");
        }
    }

    private static OpenAiClientService.LlmResult failed(String message) {
        return new OpenAiClientService.LlmResult(message, 0, true);
    }

    private static String trim(String v) { return v == null ? "" : v.trim(); }
    private static boolean hasText(String v) { return v != null && !v.trim().isEmpty(); }
}
