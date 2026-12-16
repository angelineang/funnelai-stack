package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

@Service
public class MetaWhatsAppService {

    private static final Logger log = LoggerFactory.getLogger(MetaWhatsAppService.class);
    /** WhatsApp audio cap. The file is transcribed and not stored. */
    static final int MAX_AUDIO_BYTES = 16 * 1024 * 1024;

    private final RestTemplate restTemplate;
    private final MetaProperties metaProperties;
    private final AppProperties appProperties;
    private final TenantRepository tenantRepository;
    private final TelemetryService telemetryService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public MetaWhatsAppService(RestTemplate restTemplate,
                               MetaProperties metaProperties,
                               AppProperties appProperties,
                               TenantRepository tenantRepository,
                               TelemetryService telemetryService) {
        this.restTemplate = restTemplate;
        this.metaProperties = metaProperties;
        this.appProperties = appProperties;
        this.tenantRepository = tenantRepository;
        this.telemetryService = telemetryService;
    }

    public void sendText(String phoneNumberId, String toWaUser, String text) {
        Tenant tenant = resolveTenant(phoneNumberId);
        Long tenantId = tenant == null ? null : tenant.getId();
        String tenantCode = tenant == null ? null : tenant.getCode();
        String detail = "{\"to\":\"" + safe(toWaUser) + "\",\"preview\":\""
                + safe(TelemetryService.preview(text, 160)) + "\"}";
        if (appProperties.getMockMeta().isEnabled()) {
            log.warn("[MOCK META] outbound skipped — APP_MOCK_META=true. to={} phoneNumberId={}",
                    toWaUser, phoneNumberId);
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    "mock:" + phoneNumberId, detail + ",\"mock\":true", tenantId, tenantCode, 200);
            return;
        }
        String token = metaProperties.getWhatsapp().getAccessToken();
        if (token == null || token.trim().isEmpty() || "changeme".equalsIgnoreCase(token.trim())) {
            log.error("WhatsApp outbound blocked: META_ACCESS_TOKEN missing on server (phoneNumberId={})",
                    phoneNumberId);
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    phoneNumberId, "{\"error\":\"META_ACCESS_TOKEN missing\"}", tenantId, tenantCode, 500);
            throw new IllegalStateException("META_ACCESS_TOKEN is not set on the server");
        }
        if (phoneNumberId == null || phoneNumberId.trim().isEmpty()) {
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    "", "{\"error\":\"phone_number_id missing\"}", tenantId, tenantCode, 500);
            throw new IllegalStateException("WhatsApp phone_number_id is missing");
        }
        try {
            String url = metaProperties.getWhatsapp().getApiBase()
                    + "/" + phoneNumberId.trim() + "/messages";

            ObjectNode body = objectMapper.createObjectNode();
            body.put("messaging_product", "whatsapp");
            body.put("to", toWaUser);
            body.put("type", "text");
            ObjectNode textNode = body.putObject("text");
            textNode.put("body", text);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(token.trim());

            restTemplate.exchange(url, HttpMethod.POST, new HttpEntity<String>(body.toString(), headers), String.class);
            log.info("WhatsApp outbound ok phoneNumberId={} to={}", phoneNumberId, toWaUser);
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    phoneNumberId.trim(), detail, tenantId, tenantCode, 200);
        } catch (RestClientResponseException e) {
            String err = graphError(e.getResponseBodyAsString());
            log.error("WhatsApp Graph send failed phoneNumberId={} to={} http={} detail={}",
                    phoneNumberId, toWaUser, e.getRawStatusCode(), err);
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    phoneNumberId, "{\"error\":\"" + safe(err) + "\"}", tenantId, tenantCode, e.getRawStatusCode());
            throw new IllegalStateException("WhatsApp send failed: " + err, e);
        } catch (Exception e) {
            log.error("Failed to send WhatsApp message phoneNumberId={} to={}", phoneNumberId, toWaUser, e);
            telemetryService.recordOutbound(TelemetryService.MODULE_WHATSAPP, "whatsapp.sendText",
                    phoneNumberId, "{\"error\":\"" + safe(e.getMessage()) + "\"}", tenantId, tenantCode, 500);
            throw new IllegalStateException("WhatsApp send failed", e);
        }
    }

    /**
     * Downloads one WhatsApp voice or audio attachment. The Graph media URL is short-lived
     * and is not returned to the caller.
     */
    public WhatsAppMedia downloadMedia(String mediaId) {
        if (mediaId == null || mediaId.trim().isEmpty()) {
            throw new IllegalArgumentException("That voice message has no audio.");
        }
        if (appProperties.getMockMeta().isEnabled()) {
            throw new IllegalStateException("Voice messages need a live WhatsApp connection.");
        }
        String token = metaProperties.getWhatsapp().getAccessToken();
        if (token == null || token.trim().isEmpty() || "changeme".equalsIgnoreCase(token.trim())) {
            throw new IllegalStateException("META_ACCESS_TOKEN is not set on the server");
        }
        String metaUrl = metaProperties.getWhatsapp().getApiBase() + "/" + mediaId.trim();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token.trim());
        ResponseEntity<String> meta;
        try {
            meta = restTemplate.exchange(metaUrl, HttpMethod.GET, new HttpEntity<String>(headers), String.class);
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("WhatsApp media lookup failed: " + graphError(e.getResponseBodyAsString()), e);
        }
        String[] located = mediaLocator(meta.getBody());
        byte[] bytes = readAudio(located[0], token.trim());
        WhatsAppMedia media = new WhatsAppMedia();
        media.setBytes(bytes);
        media.setMimeType(located[1]);
        return media;
    }

    /** {@code [downloadUrl, mime]}. The download URL is not logged by this method. */
    static String[] mediaLocator(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("WhatsApp did not return the voice file.");
        }
        try {
            JsonNode node = new ObjectMapper().readTree(json);
            String url = node.path("url").asText("");
            String mime = node.path("mime_type").asText("");
            long size = node.path("file_size").asLong(0L);
            if (url.isEmpty()) {
                throw new IllegalArgumentException("WhatsApp did not return the voice file.");
            }
            if (size > MAX_AUDIO_BYTES) {
                throw new IllegalArgumentException("That voice message is too long.");
            }
            return new String[] {url, mime};
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("WhatsApp did not return the voice file.");
        }
    }

    private byte[] readAudio(String url, String token) {
        String current = url;
        try {
            for (int hop = 0; hop < 3; hop++) {
                HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("Authorization", "Bearer " + token);
                conn.setRequestProperty("User-Agent", "FunnelAI");
                int status = conn.getResponseCode();
                if (status >= 300 && status < 400) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (loc == null || loc.trim().isEmpty()) {
                        throw new IllegalStateException("WhatsApp media download was redirected with no location.");
                    }
                    current = absolute(current, loc.trim());
                    continue;
                }
                if (status >= 400) {
                    conn.disconnect();
                    throw new IllegalStateException("WhatsApp media download failed: HTTP " + status);
                }
                InputStream in = conn.getInputStream();
                try {
                    return readLimited(in, MAX_AUDIO_BYTES);
                } finally {
                    in.close();
                    conn.disconnect();
                }
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("WhatsApp media download failed", ex);
        }
        throw new IllegalStateException("WhatsApp media download was redirected too many times.");
    }

    static String absolute(String current, String location) {
        if (location.startsWith("http://") || location.startsWith("https://")) {
            return location;
        }
        try {
            return new URL(new URL(current), location).toString();
        } catch (Exception ex) {
            return location;
        }
    }

    static byte[] readLimited(InputStream in, int max) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) >= 0) {
            total += n;
            if (total > max) {
                throw new IllegalArgumentException("That voice message is too long.");
            }
            out.write(buf, 0, n);
        }
        if (out.size() == 0) {
            throw new IllegalArgumentException("That voice message is empty.");
        }
        return out.toByteArray();
    }

    public boolean verifyWebhook(String mode, String token, String challenge) {
        return "subscribe".equals(mode)
                && metaProperties.getWhatsapp().getVerifyToken() != null
                && metaProperties.getWhatsapp().getVerifyToken().equals(token)
                && challenge != null;
    }

    private Tenant resolveTenant(String phoneNumberId) {
        if (phoneNumberId == null || phoneNumberId.trim().isEmpty()) {
            return null;
        }
        return tenantRepository.findByMetaPhoneNumberId(phoneNumberId.trim()).orElse(null);
    }

    private static String safe(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "'");
    }

    private String graphError(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "empty Graph body";
        }
        try {
            JsonNode err = objectMapper.readTree(raw).path("error");
            if (err.isMissingNode() || err.isNull()) {
                return raw.length() > 240 ? raw.substring(0, 240) : raw;
            }
            int code = err.path("code").asInt(0);
            String message = err.path("message").asText("");
            String details = err.path("error_data").path("details").asText("");
            if (details.isEmpty()) {
                details = err.path("error_user_msg").asText("");
            }
            StringBuilder out = new StringBuilder();
            if (code != 0) {
                out.append('(').append('#').append(code).append(')');
            }
            if (!message.isEmpty()) {
                if (out.length() > 0) {
                    out.append(' ');
                }
                out.append(message);
            }
            if (!details.isEmpty()) {
                out.append(" — ").append(details);
            }
            return out.length() > 0 ? out.toString() : raw;
        } catch (Exception ex) {
            return raw.length() > 240 ? raw.substring(0, 240) : raw;
        }
    }
}
