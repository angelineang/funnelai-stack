package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

@Service
public class MetaWhatsAppService {

    private static final Logger log = LoggerFactory.getLogger(MetaWhatsAppService.class);

    private final RestTemplate restTemplate;
    private final MetaProperties metaProperties;
    private final AppProperties appProperties;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public MetaWhatsAppService(RestTemplate restTemplate,
                               MetaProperties metaProperties,
                               AppProperties appProperties) {
        this.restTemplate = restTemplate;
        this.metaProperties = metaProperties;
        this.appProperties = appProperties;
    }

    public void sendText(String phoneNumberId, String toWaUser, String text) {
        if (appProperties.getMockMeta().isEnabled()) {
            log.warn("[MOCK META] outbound skipped — APP_MOCK_META=true. to={} phoneNumberId={}",
                    toWaUser, phoneNumberId);
            return;
        }
        String token = metaProperties.getWhatsapp().getAccessToken();
        if (token == null || token.trim().isEmpty() || "changeme".equalsIgnoreCase(token.trim())) {
            log.error("WhatsApp outbound blocked: META_ACCESS_TOKEN missing on server (phoneNumberId={})",
                    phoneNumberId);
            throw new IllegalStateException("META_ACCESS_TOKEN is not set on the server");
        }
        if (phoneNumberId == null || phoneNumberId.trim().isEmpty()) {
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
        } catch (RestClientResponseException e) {
            String detail = graphError(e.getResponseBodyAsString());
            log.error("WhatsApp Graph send failed phoneNumberId={} to={} http={} detail={}",
                    phoneNumberId, toWaUser, e.getRawStatusCode(), detail);
            throw new IllegalStateException("WhatsApp send failed: " + detail, e);
        } catch (Exception e) {
            log.error("Failed to send WhatsApp message phoneNumberId={} to={}", phoneNumberId, toWaUser, e);
            throw new IllegalStateException("WhatsApp send failed", e);
        }
    }

    public boolean verifyWebhook(String mode, String token, String challenge) {
        return "subscribe".equals(mode)
                && metaProperties.getWhatsapp().getVerifyToken() != null
                && metaProperties.getWhatsapp().getVerifyToken().equals(token)
                && challenge != null;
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
