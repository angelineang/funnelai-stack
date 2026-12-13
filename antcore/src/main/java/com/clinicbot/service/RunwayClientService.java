package com.clinicbot.service;

import com.clinicbot.config.RunwayProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 * Runway Dev text-to-video and text-to-speech (partner models hosted on Runway).
 * Generation is async: create returns a task id; poll {@link #getTask}.
 */
@Service
public class RunwayClientService {

    private static final Logger log = LoggerFactory.getLogger(RunwayClientService.class);

    public static final String MODEL_RUNWAY = "gen4.5";
    public static final String MODEL_SEEDANCE = "seedance2_5";
    public static final String MODEL_KLING = "kling_4";
    public static final String MODEL_ELEVEN = "eleven_v4";
    public static final String DEFAULT_VOICE_PRESET = "Maya";
    public static final String DEFAULT_GEMINI_VOICE = "Kore";

    private final RestTemplate restTemplate;
    private final RunwayProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RunwayClientService(RestTemplate restTemplate, RunwayProperties properties) {
        this.restTemplate = restTemplate;
        this.properties = properties;
    }

    public boolean isConfigured() {
        return hasText(apiKey());
    }

    public String apiKey() {
        return properties == null ? "" : trim(properties.getApiKey());
    }

    public TaskStart startTextToVideo(String promptText) {
        return startTextToVideo(promptText, null);
    }

    /**
     * Starts {@code POST /v1/text_to_video}. {@code modelOverride} selects gen4.5 / seedance2_5 / etc.
     */
    public TaskStart startTextToVideo(String promptText, String modelOverride) {
        String key = apiKey();
        if (!hasText(key)) {
            return TaskStart.failed("RUNWAY_API_KEY is missing.");
        }
        if (!hasText(promptText)) {
            return TaskStart.failed("A prompt is required.");
        }
        String model = hasText(modelOverride)
                ? modelOverride.trim()
                : (hasText(properties.getModel()) ? properties.getModel().trim() : MODEL_RUNWAY);
        String ratio = hasText(properties.getRatio()) ? properties.getRatio().trim() : "1280:720";
        int duration = properties.getDuration() > 0 ? properties.getDuration() : 5;
        String modelLower = model.toLowerCase();
        int maxPrompt = 1000;
        if (modelLower.contains("seedance")) {
            maxPrompt = 15000;
        } else if (modelLower.contains("kling")) {
            maxPrompt = 26000;
        }
        String prompt = promptText.trim();
        if (prompt.length() > maxPrompt) {
            prompt = prompt.substring(0, maxPrompt);
        }
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("model", model);
            body.put("promptText", prompt);
            body.put("ratio", ratio);
            body.put("duration", duration);

            ResponseEntity<String> response = restTemplate.exchange(
                    base() + "/v1/text_to_video",
                    HttpMethod.POST,
                    new HttpEntity<String>(body.toString(), headers(key)),
                    String.class);
            JsonNode root = objectMapper.readTree(response.getBody());
            String id = root.path("id").asText("").trim();
            if (!hasText(id)) {
                return TaskStart.failed("Runway did not return a task id.");
            }
            return TaskStart.ok(id, model);
        } catch (HttpStatusCodeException ex) {
            log.warn("Runway text_to_video failed HTTP {}: {}", ex.getRawStatusCode(), shortBody(ex));
            return TaskStart.failed("Runway HTTP " + ex.getRawStatusCode() + ": " + shortBody(ex));
        } catch (Exception ex) {
            log.warn("Runway text_to_video failed: {}", ex.getMessage());
            return TaskStart.failed("Runway request failed: " + safeMsg(ex));
        }
    }

    public TaskStart startTextToSpeech(String promptText, String modelOverride) {
        return startTextToSpeech(promptText, modelOverride, null);
    }

    /**
     * Starts {@code POST /v1/text_to_speech}. Eleven models need a preset voice (default Maya).
     * Gemini TTS uses turns + voiceIds. Seed Audio uses promptText only.
     */
    public TaskStart startTextToSpeech(String promptText, String modelOverride, String voicePreset) {
        String key = apiKey();
        if (!hasText(key)) {
            return TaskStart.failed("RUNWAY_API_KEY is missing.");
        }
        if (!hasText(promptText)) {
            return TaskStart.failed("A script is required.");
        }
        String model = hasText(modelOverride) ? modelOverride.trim() : MODEL_ELEVEN;
        String modelLower = model.toLowerCase();
        int maxPrompt = modelLower.contains("gemini") ? 4000 : (modelLower.contains("seed_audio") ? 2048 : 2500);
        String prompt = promptText.trim();
        if (prompt.length() > maxPrompt) {
            prompt = prompt.substring(0, maxPrompt);
        }
        String preset = hasText(voicePreset) ? voicePreset.trim() : DEFAULT_VOICE_PRESET;
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("model", model);
            if (modelLower.contains("gemini")) {
                com.fasterxml.jackson.databind.node.ArrayNode voiceIds = body.putArray("voiceIds");
                voiceIds.add(DEFAULT_GEMINI_VOICE);
                com.fasterxml.jackson.databind.node.ArrayNode turns = body.putArray("turns");
                ObjectNode turn = turns.addObject();
                turn.put("text", prompt);
            } else {
                body.put("promptText", prompt);
                if (modelLower.contains("eleven")) {
                    ObjectNode voice = body.putObject("voice");
                    voice.put("type", "runway-preset");
                    voice.put("presetId", preset);
                }
            }

            ResponseEntity<String> response = restTemplate.exchange(
                    base() + "/v1/text_to_speech",
                    HttpMethod.POST,
                    new HttpEntity<String>(body.toString(), headers(key)),
                    String.class);
            JsonNode root = objectMapper.readTree(response.getBody());
            String id = root.path("id").asText("").trim();
            if (!hasText(id)) {
                return TaskStart.failed("Runway did not return a speech task id.");
            }
            return TaskStart.ok(id, model);
        } catch (HttpStatusCodeException ex) {
            log.warn("Runway text_to_speech failed HTTP {}: {}", ex.getRawStatusCode(), shortBody(ex));
            return TaskStart.failed("Runway HTTP " + ex.getRawStatusCode() + ": " + shortBody(ex));
        } catch (Exception ex) {
            log.warn("Runway text_to_speech failed: {}", ex.getMessage());
            return TaskStart.failed("Runway speech request failed: " + safeMsg(ex));
        }
    }

    public TaskStatus getTask(String taskId) {
        String key = apiKey();
        if (!hasText(key)) {
            return TaskStatus.failed("RUNWAY_API_KEY is missing.");
        }
        if (!hasText(taskId)) {
            return TaskStatus.failed("Task id is missing.");
        }
        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    base() + "/v1/tasks/" + taskId.trim(),
                    HttpMethod.GET,
                    new HttpEntity<Void>(headers(key)),
                    String.class);
            JsonNode root = objectMapper.readTree(response.getBody());
            String status = root.path("status").asText("").trim().toUpperCase();
            String failure = root.path("failure").asText("").trim();
            String outputUrl = "";
            JsonNode output = root.path("output");
            if (output.isArray() && output.size() > 0) {
                outputUrl = output.path(0).asText("").trim();
            }
            return new TaskStatus(status, outputUrl, failure, false);
        } catch (HttpStatusCodeException ex) {
            log.warn("Runway getTask failed HTTP {}: {}", ex.getRawStatusCode(), shortBody(ex));
            return TaskStatus.failed("Runway HTTP " + ex.getRawStatusCode() + ": " + shortBody(ex));
        } catch (Exception ex) {
            log.warn("Runway getTask failed: {}", ex.getMessage());
            return TaskStatus.failed("Runway poll failed: " + safeMsg(ex));
        }
    }

    private HttpHeaders headers(String key) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(java.util.Collections.singletonList(MediaType.APPLICATION_JSON));
        headers.setBearerAuth(key);
        String version = hasText(properties.getVersion()) ? properties.getVersion().trim() : "2024-11-06";
        headers.set("X-Runway-Version", version);
        return headers;
    }

    private String base() {
        String base = properties.getBaseUrl() == null ? "" : properties.getBaseUrl().trim();
        if (!hasText(base)) {
            base = "https://api.dev.runwayml.com";
        }
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    private static String shortBody(HttpStatusCodeException ex) {
        String body = ex.getResponseBodyAsString();
        if (body == null) {
            return "";
        }
        String t = body.trim().replaceAll("\\s+", " ");
        return t.length() > 180 ? t.substring(0, 180) + "…" : t;
    }

    private static String safeMsg(Exception ex) {
        String m = ex.getMessage();
        return m == null || m.trim().isEmpty() ? ex.getClass().getSimpleName() : m.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    public static final class TaskStart {
        private final String taskId;
        private final String model;
        private final String error;
        private final boolean failed;

        private TaskStart(String taskId, String model, String error, boolean failed) {
            this.taskId = taskId;
            this.model = model;
            this.error = error;
            this.failed = failed;
        }

        public static TaskStart ok(String taskId, String model) {
            return new TaskStart(taskId, model, "", false);
        }

        public static TaskStart failed(String error) {
            return new TaskStart("", "", error, true);
        }

        public String getTaskId() {
            return taskId;
        }

        public String getModel() {
            return model;
        }

        public String getError() {
            return error;
        }

        public boolean isFailed() {
            return failed;
        }
    }

    public static final class TaskStatus {
        private final String status;
        private final String outputUrl;
        private final String failure;
        private final boolean error;

        public TaskStatus(String status, String outputUrl, String failure, boolean error) {
            this.status = status == null ? "" : status;
            this.outputUrl = outputUrl == null ? "" : outputUrl;
            this.failure = failure == null ? "" : failure;
            this.error = error;
        }

        public static TaskStatus failed(String message) {
            return new TaskStatus("FAILED", "", message, true);
        }

        public String getStatus() {
            return status;
        }

        public String getOutputUrl() {
            return outputUrl;
        }

        public String getFailure() {
            return failure;
        }

        public boolean isError() {
            return error;
        }

        public boolean isSucceeded() {
            return "SUCCEEDED".equalsIgnoreCase(status);
        }

        public boolean isFailed() {
            return error || "FAILED".equalsIgnoreCase(status) || "CANCELLED".equalsIgnoreCase(status);
        }

        public boolean isRunning() {
            return "PENDING".equalsIgnoreCase(status)
                    || "THROTTLED".equalsIgnoreCase(status)
                    || "RUNNING".equalsIgnoreCase(status);
        }
    }
}
