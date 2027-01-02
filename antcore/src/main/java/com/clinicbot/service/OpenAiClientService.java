package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.OpenAiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.Base64;

/**
 * Chat + embeddings on the public OpenAI API (ChatGPT).
 * Priority: mock (local demo) -> public OpenAI API.
 */
@Service
public class OpenAiClientService {

    private static final Logger log = LoggerFactory.getLogger(OpenAiClientService.class);

    private final RestTemplate restTemplate;
    private final OpenAiProperties openAiProperties;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public OpenAiClientService(RestTemplate restTemplate,
                               OpenAiProperties openAiProperties,
                               AppProperties appProperties) {
        this.restTemplate = restTemplate;
        this.openAiProperties = openAiProperties;
        this.appProperties = appProperties;
    }

    public String provider() {
        if (appProperties.getMockAi().isEnabled()) {
            return "MOCK";
        }
        return "OPENAI";
    }

    public float[] embed(String text) {
        if ("MOCK".equals(provider())) {
            return mockEmbed(text);
        }
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("input", text);
            body.put("model", openAiProperties.getEmbedModel());
            String url = trimSlash(openAiProperties.getBaseUrl()) + "/embeddings";
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.POST, new HttpEntity<String>(body.toString(), openAiHeaders()), String.class);
            JsonNode arr = objectMapper.readTree(response.getBody()).path("data").path(0).path("embedding");
            float[] out = new float[arr.size()];
            for (int i = 0; i < arr.size(); i++) {
                out[i] = (float) arr.get(i).asDouble();
            }
            return out;
        } catch (Exception e) {
            log.error("embed failed via {}, falling back to mock", provider(), e);
            return mockEmbed(text);
        }
    }

    public LlmResult chat(String systemPrompt, String userPrompt) {
        return chat(systemPrompt, userPrompt, null, null);
    }

    /**
     * Short BOT/HUMAN (or similar) classification on the cheap platform chat model.
     * Mock and API failures return an error result so callers can fail open.
     */
    public LlmResult classifyShort(String systemPrompt, String userPrompt) {
        if ("MOCK".equals(provider())) {
            return new LlmResult("BOT", 0, true);
        }
        if (!hasText(openAiProperties.getApiKey())) {
            return new LlmResult("", 0, true);
        }
        try {
            ObjectNode body = chatBody(systemPrompt, userPrompt);
            body.put("model", openAiProperties.getChatModel());
            // Enough for labels like price_sensitive / disinterested (and BOT/HUMAN).
            body.put("max_tokens", 16);
            body.put("temperature", 0);
            String url = trimSlash(openAiProperties.getBaseUrl()) + "/chat/completions";
            return readChat(url, body, openAiHeaders());
        } catch (Exception e) {
            log.warn("classifyShort failed via {}: {}", provider(), e.getMessage());
            return new LlmResult("", 0, true);
        }
    }

    /**
     * Structured intent classification on the cheap platform chat model.
     * Caller supplies a JSON-only system prompt and validates every field;
     * mock and API failures return an error result so callers fail open.
     */
    public LlmResult classifyJson(String systemPrompt, String userPrompt) {
        if ("MOCK".equals(provider()) || !hasText(openAiProperties.getApiKey())) {
            return new LlmResult("", 0, true);
        }
        try {
            ObjectNode body = chatBody(systemPrompt, userPrompt);
            body.put("model", openAiProperties.getChatModel());
            body.put("max_tokens", 90);
            body.put("temperature", 0);
            String url = trimSlash(openAiProperties.getBaseUrl()) + "/chat/completions";
            return readChat(url, body, openAiHeaders());
        } catch (Exception e) {
            log.warn("classifyJson failed via {}: {}", provider(), e.getMessage());
            return new LlmResult("", 0, true);
        }
    }

    /**
     * Short creative reply on the cheap platform chat model (higher temperature).
     * Used for greetings so each hello is freshly written — never a cached / canned line.
     */
    public LlmResult chatCreative(String systemPrompt, String userPrompt) {
        if ("MOCK".equals(provider())) {
            return new LlmResult("Hey! Good to hear from you — what's on your mind?", 12)
                    .withRoute("openai", "GENERAL");
        }
        if (!hasText(openAiProperties.getApiKey())) {
            return new LlmResult("", 0, true);
        }
        try {
            ObjectNode body = chatBody(systemPrompt, userPrompt);
            body.put("model", openAiProperties.getChatModel());
            body.put("max_tokens", 120);
            body.put("temperature", 0.9);
            String url = trimSlash(openAiProperties.getBaseUrl()) + "/chat/completions";
            return readChat(url, body, openAiHeaders()).withRoute("openai", "GENERAL");
        } catch (Exception e) {
            log.warn("chatCreative failed via {}: {}", provider(), e.getMessage());
            return new LlmResult("", 0, true);
        }
    }

    /**
     * companyKey sends this chat to the public OpenAI API with that key.
     * A blank value keeps mock, or the platform OpenAI key.
     * Embeddings stay on the platform path.
     */
    public LlmResult chat(String systemPrompt, String userPrompt, String companyKey) {
        return chat(systemPrompt, userPrompt, companyKey, null);
    }

    /** modelOverride replaces the env / yml chat model when set (DB-configured models). */
    public LlmResult chat(String systemPrompt, String userPrompt, String companyKey, String modelOverride) {
        if (hasText(companyKey)) {
            return publicChat(systemPrompt, userPrompt, companyKey.trim(), modelOverride);
        }
        if ("MOCK".equals(provider())) {
            String answer = "[MOCK AI] " + userPrompt;
            if (answer.length() > 280) {
                answer = answer.substring(0, 280) + "...";
            }
            return new LlmResult(answer, 0);
        }
        try {
            ObjectNode body = chatBody(systemPrompt, userPrompt);
            body.put("model", chatModel(modelOverride));
            String url = trimSlash(openAiProperties.getBaseUrl()) + "/chat/completions";
            return readChat(url, body, openAiHeaders());
        } catch (Exception e) {
            log.error("chat failed via {}", provider(), e);
            return new LlmResult("Sorry, I am temporarily unavailable. / Maaf, sistem sementara tidak tersedia.", 0);
        }
    }

    private LlmResult publicChat(String systemPrompt, String userPrompt, String apiKey, String modelOverride) {
        try {
            ObjectNode body = chatBody(systemPrompt, userPrompt);
            body.put("model", chatModel(modelOverride));
            String url = trimSlash(openAiProperties.getBaseUrl()) + "/chat/completions";
            return readChat(url, body, bearerHeaders(apiKey));
        } catch (Exception e) {
            log.error("chat failed via company OPENAI key: {}", e.getClass().getSimpleName());
            return new LlmResult("Sorry, I am temporarily unavailable. / Maaf, sistem sementara tidak tersedia.", 0);
        }
    }

    private String chatModel(String modelOverride) {
        if (hasText(modelOverride)) {
            return modelOverride.trim();
        }
        return openAiProperties.getChatModel();
    }

    private ObjectNode chatBody(String systemPrompt, String userPrompt) {
        ObjectNode body = objectMapper.createObjectNode();
        ArrayNode messages = body.putArray("messages");
        ObjectNode sys = messages.addObject();
        sys.put("role", "system");
        sys.put("content", systemPrompt);
        ObjectNode user = messages.addObject();
        user.put("role", "user");
        user.put("content", userPrompt);
        return body;
    }

    private LlmResult readChat(String url, ObjectNode body, HttpHeaders headers) throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.POST, new HttpEntity<String>(body.toString(), headers), String.class);
        JsonNode root = objectMapper.readTree(response.getBody());
        String content = root.path("choices").path(0).path("message").path("content").asText("");
        int tokens = root.path("usage").path("total_tokens").asInt(0);
        return new LlmResult(content, tokens);
    }

    /** Reads visible text from a photo. Does not invent lines that are not in the image. */
    public String readImage(byte[] bytes, String mime) {
        return readImage(bytes, mime, null);
    }

    /** companyKey reads the photo with the public OpenAI API. A blank value keeps the platform path. */
    public String readImage(byte[] bytes, String mime, String companyKey) {
        if (hasText(companyKey)) {
            return readImageWithKey(bytes, mime, companyKey.trim());
        }
        if ("MOCK".equals(provider())) {
            throw new IllegalArgumentException("A photo needs the OpenAI key before its text can be stored.");
        }
        try {
            ObjectNode body = imageBody(bytes, mime);
            body.put("model", openAiProperties.getChatModel());
            String url = trimSlash(openAiProperties.getBaseUrl()) + "/chat/completions";
            return readImageResponse(url, body, openAiHeaders());
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("image read failed via {}", provider(), ex);
            throw new IllegalArgumentException("That photo could not be read.");
        }
    }

    /** Describes a sticker/photo (subject, emotion, any text) for a social reply. */
    public String describeImage(byte[] bytes, String mime) {
        if ("MOCK".equals(provider())) {
            throw new IllegalArgumentException("Vision needs the OpenAI key.");
        }
        try {
            ObjectNode body = imageBody(bytes, mime,
                    "Describe this sticker or photo in 1-2 short sentences: subject, emotion or gesture, "
                            + "and any visible text exactly. Do not invent anything not visible. Plain text only.",
                    "What does this image show?");
            body.put("model", openAiProperties.getChatModel());
            String url = trimSlash(openAiProperties.getBaseUrl()) + "/chat/completions";
            return readImageResponse(url, body, openAiHeaders());
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("image describe failed via {}: {}", provider(), ex.getClass().getSimpleName());
            throw new IllegalArgumentException("That image could not be described.");
        }
    }

    private String readImageWithKey(byte[] bytes, String mime, String apiKey) {
        try {
            ObjectNode body = imageBody(bytes, mime);
            body.put("model", openAiProperties.getChatModel());
            String url = trimSlash(openAiProperties.getBaseUrl()) + "/chat/completions";
            return readImageResponse(url, body, bearerHeaders(apiKey));
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("image read failed via company OPENAI key: {}", ex.getClass().getSimpleName());
            throw new IllegalArgumentException("That photo could not be read.");
        }
    }

    private ObjectNode imageBody(byte[] bytes, String mime) {
        return imageBody(bytes, mime, null, null);
    }

    private ObjectNode imageBody(byte[] bytes, String mime, String systemPrompt, String userPrompt) {
        ObjectNode body = objectMapper.createObjectNode();
        ArrayNode messages = body.putArray("messages");
        ObjectNode sys = messages.addObject();
        sys.put("role", "system");
        sys.put("content", systemPrompt == null
                ? "Copy every readable fact and line of text from the image. "
                        + "Do not add anything that is not visible. Plain text only."
                : systemPrompt);
        ObjectNode user = messages.addObject();
        user.put("role", "user");
        ArrayNode content = user.putArray("content");
        ObjectNode text = content.addObject();
        text.put("type", "text");
        text.put("text", userPrompt == null ? "Read this image for the company knowledge base." : userPrompt);
        ObjectNode image = content.addObject();
        image.put("type", "image_url");
        image.putObject("image_url").put("url", "data:" + mime + ";base64,"
                + Base64.getEncoder().encodeToString(bytes));
        return body;
    }

    /** Words spoken in a WhatsApp voice note. The audio bytes are not stored. */
    public String transcribe(byte[] audio, String filename) {
        if (audio == null || audio.length == 0) {
            throw new IllegalArgumentException("That voice message is empty.");
        }
        if ("MOCK".equals(provider()) || !hasText(openAiProperties.getApiKey())) {
            throw new IllegalArgumentException("A voice message needs the OpenAI key before it can be heard.");
        }
        final String name = filename == null || filename.trim().isEmpty() ? "voice.ogg" : filename.trim();
        if (!supportedAudioFilename(name)) {
            throw new IllegalArgumentException("That voice message format is not supported. Please send it as a voice note or type the message.");
        }
        MultiValueMap<String, Object> body = transcriptionBody(audio, name,
                resolveTranscribeModel(openAiProperties.getTranscribeModel()));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setBearerAuth(openAiProperties.getApiKey().trim());
        String url = trimSlash(openAiProperties.getBaseUrl()) + "/audio/transcriptions";
        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.POST, new HttpEntity<MultiValueMap<String, Object>>(body, headers), String.class);
            String text = transcriptOf(response.getBody());
            if (text.isEmpty()) {
                throw new IllegalArgumentException("No words could be heard in that voice message.");
            }
            return text;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("transcribe failed: {}", ex.getMessage());
            throw new IllegalArgumentException("That voice message could not be heard.");
        }
    }

    /**
     * whisper-1 shuts down 26 Feb 2027. A stale ECS .env still naming it (or
     * the other deprecated transcription models) is migrated to
     * gpt-transcribe instead of failing voice notes after shutdown.
     */
    static String resolveTranscribeModel(String configured) {
        String model = configured == null ? "" : configured.trim();
        if (model.isEmpty() || "whisper-1".equals(model) || model.startsWith("gpt-4o-transcribe")
                || model.startsWith("gpt-4o-mini-transcribe")) {
            return "gpt-transcribe";
        }
        return model;
    }

    static boolean supportedAudioFilename(String filename) {
        String name = filename == null ? "" : filename.toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".flac") || name.endsWith(".mp3") || name.endsWith(".mp4")
                || name.endsWith(".mpeg") || name.endsWith(".mpga") || name.endsWith(".m4a")
                || name.endsWith(".ogg") || name.endsWith(".wav") || name.endsWith(".webm");
    }

    static MultiValueMap<String, Object> transcriptionBody(byte[] audio, final String name, String model) {
        ByteArrayResource file = new ByteArrayResource(audio) {
            @Override
            public String getFilename() {
                return name;
            }
        };
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<String, Object>();
        body.add("file", file);
        body.add("model", model);
        body.add("response_format", "json");
        if ("gpt-transcribe".equals(model)) {
            // Expected languages for Malaysian customers; the model still
            // detects and returns the spoken language, so BM voice notes keep
            // getting BM replies. Singular "language" must not be sent.
            body.add("languages[]", "ms");
            body.add("languages[]", "en");
            body.add("languages[]", "zh");
        }
        return body;
    }

    public boolean voiceConfigured() {
        return !"MOCK".equals(provider()) && hasText(openAiProperties.getApiKey());
    }

    /** Short spoken reply (mp3 bytes). Text fallback is always kept by callers. */
    public byte[] speech(String text) {
        if (!voiceConfigured() || text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("Bot voice is not configured.");
        }
        try {
            ObjectNode body = objectMapper.createObjectNode();
            body.put("model", "tts-1");
            body.put("voice", "nova");
            body.put("input", text.trim().length() > 900 ? text.trim().substring(0, 900) : text.trim());
            body.put("response_format", "mp3");
            String url = trimSlash(openAiProperties.getBaseUrl()) + "/audio/speech";
            ResponseEntity<byte[]> response = restTemplate.exchange(
                    url, HttpMethod.POST, new HttpEntity<String>(body.toString(), openAiHeaders()), byte[].class);
            if (response.getBody() == null || response.getBody().length == 0) {
                throw new IllegalArgumentException("Bot voice could not be generated.");
            }
            return response.getBody();
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("speech failed: {}", ex.getMessage());
            throw new IllegalArgumentException("Bot voice could not be generated.");
        }
    }

    /** Text field from an OpenAI transcription response. Empty when the body is not that JSON. */
    public static String transcriptOf(String json) {
        if (json == null || json.trim().isEmpty()) {
            return "";
        }
        try {
            return new ObjectMapper().readTree(json).path("text").asText("").trim();
        } catch (Exception ex) {
            return "";
        }
    }

    private String readImageResponse(String url, ObjectNode body, HttpHeaders headers) throws Exception {
        ResponseEntity<String> response = restTemplate.exchange(
                url, HttpMethod.POST, new HttpEntity<String>(body.toString(), headers), String.class);
        String extracted = objectMapper.readTree(response.getBody())
                .path("choices").path(0).path("message").path("content").asText("").trim();
        if (extracted.isEmpty()) {
            throw new IllegalArgumentException("No text could be read from that photo.");
        }
        return extracted;
    }

    private HttpHeaders openAiHeaders() {
        return bearerHeaders(openAiProperties.getApiKey());
    }

    private HttpHeaders bearerHeaders(String apiKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);
        return headers;
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private String trimSlash(String url) {
        if (url == null) {
            return "";
        }
        if (url.endsWith("/")) {
            return url.substring(0, url.length() - 1);
        }
        return url;
    }

    private float[] mockEmbed(String text) {
        float[] v = new float[32];
        if (text == null) {
            return v;
        }
        int h = text.toLowerCase().hashCode();
        for (int i = 0; i < v.length; i++) {
            v[i] = ((h >> (i % 24)) & 0xff) / 255.0f;
        }
        return v;
    }

    @Getter
    public static class LlmResult {
        private final String content;
        private final int tokens;
        private final boolean error;
        /** Provider id that wrote this reply. Empty when the call was not routed. */
        private final String provider;
        /** PHOTO, CHINESE, TECHNICAL, or GENERAL. Empty when the call was not routed. */
        private final String routeStage;
        /** PLATFORM (Smart Routing) or BYOK (tenant's own key). Empty when untagged. */
        private final String keySource;

        public LlmResult(String content, int tokens) {
            this(content, tokens, false);
        }

        public LlmResult(String content, int tokens, boolean error) {
            this(content, tokens, error, "", "");
        }

        private LlmResult(String content, int tokens, boolean error, String provider, String routeStage) {
            this(content, tokens, error, provider, routeStage, "");
        }

        private LlmResult(String content, int tokens, boolean error, String provider, String routeStage,
                          String keySource) {
            this.content = content;
            this.tokens = tokens;
            this.error = error;
            this.provider = provider == null ? "" : provider;
            this.routeStage = routeStage == null ? "" : routeStage;
            this.keySource = keySource == null ? "" : keySource;
        }

        /** Same reply, tagged with the model that wrote it and the routing rule the message fell under. */
        public LlmResult withRoute(String provider, String routeStage) {
            return new LlmResult(content, tokens, error, provider, routeStage, keySource);
        }

        /** Same reply, tagged PLATFORM (Smart Routing credits) or BYOK (tenant's own key). */
        public LlmResult withKeySource(String keySource) {
            return new LlmResult(content, tokens, error, provider, routeStage, keySource);
        }
    }
}
