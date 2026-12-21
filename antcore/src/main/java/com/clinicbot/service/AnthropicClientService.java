package com.clinicbot.service;

import com.clinicbot.config.AnthropicProperties;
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
 * Anthropic Messages API. No fallback to OpenAI.
 */
@Service
public class AnthropicClientService {

    private static final Logger log = LoggerFactory.getLogger(AnthropicClientService.class);
    private static final String MESSAGES_URL = "https://api.anthropic.com/v1/messages";
    /** Current Haiku alias. Dated Haiku/Sonnet/Opus ids from 2024 return HTTP 404. */
    static final String LIVE_MODEL = "claude-haiku-4-5";

    private final RestTemplate restTemplate;
    private final AnthropicProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AnthropicClientService(RestTemplate restTemplate, AnthropicProperties properties) {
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

    /**
     * @param modelOverride when set, replaces the env / yml model id (DB-configured models).
     */
    public OpenAiClientService.LlmResult chat(String systemPrompt, String userPrompt,
                                              String companyKey, String modelOverride) {
        String key = hasText(companyKey) ? companyKey.trim() : trimKey(properties.getApiKey());
        if (!hasText(key)) {
            return failed("Claude chat failed: ANTHROPIC_API_KEY is missing.");
        }
        String requested = hasText(modelOverride)
                ? modelOverride.trim()
                : (properties.getModel() == null ? "" : properties.getModel().trim());
        if (requested.isEmpty()) {
            return failed("Claude chat failed: model is not set.");
        }
        String model = liveModel(requested);
        if (!model.equals(requested)) {
            log.warn("Claude model {} is retired; using {}", requested, model);
        }
        OpenAiClientService.LlmResult result = send(systemPrompt, userPrompt, key, model);
        if (result.isError() && result.getContent() != null && result.getContent().contains("HTTP 404")
                && !LIVE_MODEL.equals(model)) {
            log.warn("Claude model {} returned 404; retrying {}", model, LIVE_MODEL);
            return send(systemPrompt, userPrompt, key, LIVE_MODEL);
        }
        return result;
    }

    /** Dated 2024 Claude ids are retired and Anthropic answers 404. */
    static String liveModel(String model) {
        if (model == null) {
            return LIVE_MODEL;
        }
        String id = model.trim();
        if (id.isEmpty()
                || "claude-3-5-haiku-20241022".equals(id)
                || "claude-3-5-haiku-latest".equals(id)
                || "claude-3-haiku-20240307".equals(id)
                || "claude-3-5-sonnet-20240620".equals(id)
                || "claude-3-5-sonnet-20241022".equals(id)
                || "claude-3-opus-20240229".equals(id)
                || "claude-3-sonnet-20240229".equals(id)) {
            return LIVE_MODEL;
        }
        return id;
    }

    private OpenAiClientService.LlmResult send(String systemPrompt, String userPrompt, String key, String model) {
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("model", model);
            int maxTokens = properties.getMaxTokens() > 0 ? properties.getMaxTokens() : 1024;
            body.put("max_tokens", maxTokens);
            if (hasText(systemPrompt)) {
                // Prompt caching: static structured system block first, marked
                // ephemeral so repeat replies reuse it at cache-read price.
                ArrayNode system = body.putArray("system");
                ObjectNode block = system.addObject();
                block.put("type", "text");
                block.put("text", systemPrompt);
                if (systemPrompt.length() >= 1024) {
                    block.putObject("cache_control").put("type", "ephemeral");
                }
            }
            ArrayNode messages = body.putArray("messages");
            ObjectNode user = messages.addObject();
            user.put("role", "user");
            user.put("content", userPrompt == null ? "" : userPrompt);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-api-key", key);
            headers.set("anthropic-version", "2023-06-01");

            ResponseEntity<String> response = restTemplate.exchange(
                    MESSAGES_URL, HttpMethod.POST, new HttpEntity<String>(body.toString(), headers), String.class);
            JsonNode root = objectMapper.readTree(response.getBody());
            String text = readText(root.path("content"));
            if (!hasText(text)) {
                return failed("Claude chat failed: the response had no text.");
            }
            int tokens = root.path("usage").path("input_tokens").asInt(0)
                    + root.path("usage").path("output_tokens").asInt(0);
            return new OpenAiClientService.LlmResult(text, tokens);
        } catch (HttpStatusCodeException ex) {
            String body = ex.getResponseBodyAsString();
            log.error("Claude chat failed, HTTP {} model={} body={}",
                    ex.getRawStatusCode(), model, body == null ? "" : body);
            String hint = "";
            if (ex.getRawStatusCode() == 404) {
                hint = " Check ANTHROPIC_MODEL (retired ids return 404).";
            }
            return failed("Claude chat failed: HTTP " + ex.getRawStatusCode() + "." + hint);
        } catch (Exception ex) {
            log.error("Claude chat failed: {}", ex.getClass().getSimpleName());
            return failed("Claude chat failed: the provider did not respond.");
        }
    }

    private static String readText(JsonNode content) {
        if (content.isTextual()) {
            return content.asText("");
        }
        StringBuilder text = new StringBuilder();
        if (content.isArray()) {
            for (JsonNode block : content) {
                if ("text".equals(block.path("type").asText("text"))) {
                    text.append(block.path("text").asText(""));
                }
            }
        }
        return text.toString();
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
