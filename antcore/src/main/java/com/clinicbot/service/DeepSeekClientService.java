package com.clinicbot.service;

import com.clinicbot.config.DeepSeekProperties;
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
 * DeepSeek chat completions (OpenAI-compatible). No fallback to OpenAI.
 * Knowledge vectors are never sent here.
 */
@Service
public class DeepSeekClientService {

    private static final Logger log = LoggerFactory.getLogger(DeepSeekClientService.class);
    private static final String CHAT_URL = "https://api.deepseek.com/chat/completions";

    private final RestTemplate restTemplate;
    private final DeepSeekProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DeepSeekClientService(RestTemplate restTemplate, DeepSeekProperties properties) {
        this.restTemplate = restTemplate;
        this.properties = properties;
    }

    public OpenAiClientService.LlmResult chat(String systemPrompt, String userPrompt) {
        return chat(systemPrompt, userPrompt, null, null);
    }

    /** companyKey replaces the platform key for this call. A blank value keeps the platform key. */
    public OpenAiClientService.LlmResult chat(String systemPrompt, String userPrompt, String companyKey) {
        return chat(systemPrompt, userPrompt, companyKey, null);
    }

    /** modelOverride replaces the env/yml model when set (DB-configured models). */
    public OpenAiClientService.LlmResult chat(String systemPrompt, String userPrompt,
                                              String companyKey, String modelOverride) {
        String key = hasText(companyKey) ? companyKey.trim() : trimKey(properties.getApiKey());
        if (!hasText(key)) {
            return failed("DeepSeek chat failed: DEEPSEEK_API_KEY is missing.");
        }
        String model = hasText(modelOverride)
                ? modelOverride.trim()
                : (properties.getModel() == null ? "" : properties.getModel().trim());
        if (model.isEmpty()) {
            return failed("DeepSeek chat failed: model is not set.");
        }
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("model", model);
            int maxTokens = properties.getMaxTokens() > 0 ? properties.getMaxTokens() : 1024;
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
                return failed("DeepSeek chat failed: the response had no text.");
            }
            int tokens = root.path("usage").path("total_tokens").asInt(0);
            return new OpenAiClientService.LlmResult(text, tokens);
        } catch (HttpStatusCodeException ex) {
            log.error("DeepSeek chat failed, HTTP {}", ex.getRawStatusCode());
            return failed("DeepSeek chat failed: HTTP " + ex.getRawStatusCode() + ".");
        } catch (Exception ex) {
            log.error("DeepSeek chat failed: {}", ex.getClass().getSimpleName());
            return failed("DeepSeek chat failed: the provider did not respond.");
        }
    }

    private static OpenAiClientService.LlmResult failed(String message) {
        return new OpenAiClientService.LlmResult(message, 0, true);
    }

    private static String trimKey(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
