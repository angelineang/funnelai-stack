package com.clinicbot.service;

import com.clinicbot.config.GeminiProperties;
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
 * Google Gemini generateContent. No fallback to OpenAI.
 * Default model gemini-3.8-flash (gemini-2.0-flash shut down 2026-06-01).
 */
@Service
public class GeminiClientService {

    private static final Logger log = LoggerFactory.getLogger(GeminiClientService.class);
    private static final String GENERATE_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/";

    private final RestTemplate restTemplate;
    private final GeminiProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GeminiClientService(RestTemplate restTemplate, GeminiProperties properties) {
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
            return failed("Gemini chat failed: GEMINI_API_KEY is missing.");
        }
        String model = hasText(modelOverride)
                ? modelOverride.trim()
                : (properties.getModel() == null ? "" : properties.getModel().trim());
        if (model.isEmpty()) {
            return failed("Gemini chat failed: model is not set.");
        }
        try {
            ObjectNode body = objectMapper.createObjectNode();
            if (hasText(systemPrompt)) {
                ObjectNode system = body.putObject("systemInstruction");
                ArrayNode systemParts = system.putArray("parts");
                systemParts.addObject().put("text", systemPrompt);
            }
            ArrayNode contents = body.putArray("contents");
            ObjectNode turn = contents.addObject();
            turn.put("role", "user");
            turn.putArray("parts").addObject().put("text", userPrompt == null ? "" : userPrompt);
            int maxTokens = properties.getMaxTokens() > 0 ? properties.getMaxTokens() : 1024;
            ObjectNode generation = body.putObject("generationConfig");
            // gemini-3.8-flash thinks at MEDIUM unless told otherwise, and
            // maxOutputTokens includes those thought tokens. A comment reply
            // then runs until the read timeout: "the provider did not respond."
            boolean thinking = usesThinkingLevel(model);
            if (thinking) {
                generation.putObject("thinkingConfig").put("thinkingLevel", "LOW");
                if (maxTokens < 2048) {
                    maxTokens = 2048;
                }
            }
            generation.put("maxOutputTokens", maxTokens);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-goog-api-key", key);

            String url = GENERATE_URL + model + ":generateContent";
            try {
                return readResult(send(url, headers, body));
            } catch (HttpStatusCodeException ex) {
                if (thinking && ex.getRawStatusCode() == 400 && mentionsThinking(ex)) {
                    generation.remove("thinkingConfig");
                    return readResult(send(url, headers, body));
                }
                log.error("Gemini chat failed, HTTP {}", ex.getRawStatusCode());
                return failed("Gemini chat failed: HTTP " + ex.getRawStatusCode() + ".");
            }
        } catch (HttpStatusCodeException ex) {
            log.error("Gemini chat failed, HTTP {}", ex.getRawStatusCode());
            return failed("Gemini chat failed: HTTP " + ex.getRawStatusCode() + ".");
        } catch (Exception ex) {
            log.error("Gemini chat failed: {} {}", ex.getClass().getSimpleName(), ex.getMessage());
            String reason = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase();
            if (reason.contains("timed out") || reason.contains("timeout")) {
                return failed("Gemini chat failed: the provider timed out.");
            }
            return failed("Gemini chat failed: the provider did not respond.");
        }
    }

    /** Gemini 3 and 4 take thinkingLevel. Earlier models reject that field. */
    static boolean usesThinkingLevel(String model) {
        if (model == null) {
            return false;
        }
        String id = model.trim().toLowerCase();
        return id.startsWith("gemini-3") || id.startsWith("gemini-4");
    }

    private ResponseEntity<String> send(String url, HttpHeaders headers, ObjectNode body) {
        return restTemplate.exchange(
                url, HttpMethod.POST, new HttpEntity<String>(body.toString(), headers), String.class);
    }

    private OpenAiClientService.LlmResult readResult(ResponseEntity<String> response) throws Exception {
        if (response.getBody() == null || response.getBody().trim().isEmpty()) {
            return failed("Gemini chat failed: the response had no text.");
        }
        JsonNode root = objectMapper.readTree(response.getBody());
        if (root.hasNonNull("error")) {
            log.error("Gemini chat failed: response error object");
            return failed("Gemini chat failed: the provider rejected the request.");
        }
        String text = readText(root.path("candidates").path(0).path("content").path("parts"));
        if (!hasText(text)) {
            return failed("Gemini chat failed: the response had no text.");
        }
        int tokens = root.path("usageMetadata").path("totalTokenCount").asInt(0);
        return new OpenAiClientService.LlmResult(text, tokens);
    }

    private static boolean mentionsThinking(HttpStatusCodeException ex) {
        String body = ex.getResponseBodyAsString();
        return body != null && body.toLowerCase().contains("thinking");
    }

    private static String readText(JsonNode parts) {
        StringBuilder text = new StringBuilder();
        if (parts.isArray()) {
            for (JsonNode part : parts) {
                if (part.path("thought").asBoolean(false)) {
                    continue;
                }
                text.append(part.path("text").asText(""));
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
