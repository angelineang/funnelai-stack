package com.clinicbot.service;

import com.clinicbot.config.SpeechmaticsProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Speechmatics Melia 1 batch transcription behind SPEECHMATICS_ENABLED +
 * SPEECHMATICS_API_KEY. Not the default provider: VoiceNoteService tries
 * it only when enabled and falls back to OpenAI gpt-transcribe on any
 * failure. Melia 1 is automatic multilingual — language "multi" (never
 * "auto", which Melia rejects) with ms/en/zh hints for Malaysian audio.
 * Training opt-in stays OFF at account level; no request field enables it.
 */
@Service
public class SpeechmaticsTranscriptionService {

    private static final Logger log = LoggerFactory.getLogger(SpeechmaticsTranscriptionService.class);

    private final RestTemplate restTemplate;
    private final SpeechmaticsProperties properties;
    private final ObjectMapper objectMapper = new ObjectMapper();
    /** Tenant-scoped usage counters since restart: tenantId -> provider -> stats. */
    private final ConcurrentHashMap<Long, ConcurrentHashMap<String, Stats>> usage =
            new ConcurrentHashMap<Long, ConcurrentHashMap<String, Stats>>();

    static class Stats {
        final AtomicLong calls = new AtomicLong();
        final AtomicLong failures = new AtomicLong();
        final AtomicLong audioBytes = new AtomicLong();
        final AtomicLong totalLatencyMs = new AtomicLong();
    }

    public SpeechmaticsTranscriptionService(RestTemplate restTemplate,
                                            SpeechmaticsProperties properties) {
        this.restTemplate = restTemplate;
        this.properties = properties;
    }

    public boolean configured() {
        return properties.isEnabled()
                && properties.getApiKey() != null && !properties.getApiKey().trim().isEmpty();
    }

    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("provider", "speechmatics");
        out.put("model", properties.getModel());
        out.put("enabled", properties.isEnabled());
        out.put("configured", configured());
        out.put("note", configured()
                ? "Speechmatics Melia is on for voice notes, with OpenAI as fallback."
                : "Speechmatics is off. Set SPEECHMATICS_API_KEY and SPEECHMATICS_ENABLED=true in the server .env to enable it; OpenAI transcription keeps running without it.");
        return out;
    }

    static String jobConfigJson(String model) {
        return "{\"type\":\"transcription\",\"transcription_config\":{"
                + "\"model\":\"" + (model == null || model.trim().isEmpty() ? "melia-1" : model.trim()) + "\","
                + "\"language\":\"multi\","
                + "\"language_hints\":[\"ms\",\"en\",\"zh\"]}}";
    }

    /** Plain transcript, or IllegalArgumentException with plain wording. */
    public String transcribe(byte[] audio, final String filename) {
        if (audio == null || audio.length == 0) {
            throw new IllegalArgumentException("That voice message is empty.");
        }
        if (!configured()) {
            throw new IllegalArgumentException("Speechmatics transcription is not configured.");
        }
        final String name = filename == null || filename.trim().isEmpty() ? "voice.ogg" : filename.trim();
        ByteArrayResource file = new ByteArrayResource(audio) {
            @Override
            public String getFilename() {
                return name;
            }
        };
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<String, Object>();
        body.add("data_file", file);
        body.add("config", jobConfigJson(properties.getModel()));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setBearerAuth(properties.getApiKey().trim());
        String base = properties.getBaseUrl() == null ? "" : properties.getBaseUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    base + "/v2/jobs/?wait=60&format=txt", HttpMethod.POST,
                    new HttpEntity<MultiValueMap<String, Object>>(body, headers), String.class);
            String text = transcriptOf(response.getBody());
            if (text.isEmpty()) {
                throw new IllegalArgumentException("No words could be heard in that voice message.");
            }
            return text;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("speechmatics transcribe failed: {}", ex.getClass().getSimpleName());
            throw new IllegalArgumentException("That voice message could not be heard.");
        }
    }

    /** txt transcript from a wait-mode job response; empty when not done. */
    static String transcriptOf(String json) {
        if (json == null || json.trim().isEmpty()) {
            return "";
        }
        try {
            JsonNode root = new ObjectMapper().readTree(json);
            String status = root.path("status").asText("");
            if ("rejected".equals(status) || "deleted".equals(status)) {
                throw new IllegalArgumentException("That voice message could not be heard.");
            }
            if (!status.isEmpty() && !"done".equals(status)) {
                return "";
            }
            return root.path("txt").asText("").trim();
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            return "";
        }
    }

    // ------------------------------------------------------------ metering

    public void recordUsage(Long tenantId, String provider, boolean ok, long audioBytes, long latencyMs) {
        if (tenantId == null || provider == null) {
            return;
        }
        Stats stats = usage.computeIfAbsent(tenantId, id -> new ConcurrentHashMap<String, Stats>())
                .computeIfAbsent(provider, p -> new Stats());
        stats.calls.incrementAndGet();
        if (!ok) {
            stats.failures.incrementAndGet();
        }
        stats.audioBytes.addAndGet(Math.max(0, audioBytes));
        stats.totalLatencyMs.addAndGet(Math.max(0, latencyMs));
    }

    /** Per-provider counters for one company since restart (estimate only). */
    public Map<String, Object> usageFor(Long tenantId) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        ConcurrentHashMap<String, Stats> byProvider = tenantId == null ? null : usage.get(tenantId);
        if (byProvider != null) {
            for (Map.Entry<String, Stats> entry : byProvider.entrySet()) {
                Stats s = entry.getValue();
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("calls", s.calls.get());
                row.put("failures", s.failures.get());
                row.put("audioBytes", s.audioBytes.get());
                row.put("avgLatencyMs", s.calls.get() == 0 ? 0 : s.totalLatencyMs.get() / s.calls.get());
                out.put(entry.getKey(), row);
            }
        }
        return out;
    }
}
