package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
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
            log.info("[MOCK META] send to {} via {}: {}", toWaUser, phoneNumberId, text);
            return;
        }
        try {
            String url = metaProperties.getWhatsapp().getApiBase()
                    + "/" + phoneNumberId + "/messages";

            ObjectNode body = objectMapper.createObjectNode();
            body.put("messaging_product", "whatsapp");
            body.put("to", toWaUser);
            body.put("type", "text");
            ObjectNode textNode = body.putObject("text");
            textNode.put("body", text);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(metaProperties.getWhatsapp().getAccessToken());

            restTemplate.exchange(url, HttpMethod.POST, new HttpEntity<String>(body.toString(), headers), String.class);
        } catch (Exception e) {
            log.error("Failed to send WhatsApp message", e);
            throw new IllegalStateException("WhatsApp send failed", e);
        }
    }

    public boolean verifyWebhook(String mode, String token, String challenge) {
        return "subscribe".equals(mode)
                && metaProperties.getWhatsapp().getVerifyToken() != null
                && metaProperties.getWhatsapp().getVerifyToken().equals(token)
                && challenge != null;
    }
}
