package com.clinicbot.service;

import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.service.CustomerMessageService.ReplySender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

/** Receives one company's Telegram bot updates and answers with that company's bot. */
@Service
public class TelegramInboundService {

    private static final Logger log = LoggerFactory.getLogger(TelegramInboundService.class);

    private final TenantService tenantService;
    private final CompanyChannelRepository channels;
    private final CustomerMessageService customerMessageService;
    private final ObjectMapper objectMapper;
    private final RestTemplate http;

    public TelegramInboundService(TenantService tenantService,
                                  CompanyChannelRepository channels,
                                  CustomerMessageService customerMessageService,
                                  ObjectMapper objectMapper) {
        this.tenantService = tenantService;
        this.channels = channels;
        this.customerMessageService = customerMessageService;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(8000);
        factory.setReadTimeout(20000);
        this.http = new RestTemplate(factory);
    }

    public void registerWebhook(String botToken, String callbackUrl) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("url", callbackUrl);
        body.put("secret_token", TelegramBot.secret(botToken));
        body.put("allowed_updates", new String[] {"message"});
        JsonNode result = post(botToken, "setWebhook", body);
        if (!result.path("ok").asBoolean(false)) {
            String description = result.path("description").asText("Telegram did not register the webhook.");
            throw new IllegalArgumentException(description);
        }
    }

    public void removeWebhook(String botToken) {
        if (botToken == null || botToken.trim().isEmpty()) {
            return;
        }
        try {
            post(botToken, "deleteWebhook", new LinkedHashMap<String, Object>());
        } catch (RuntimeException ex) {
            log.warn("Telegram webhook was not removed");
        }
    }

    public void handle(String tenantCode, String secret, String body) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        CompanyChannel row = channels.findByTenantIdAndPlatform(tenant.getId(), "telegram").orElse(null);
        if (row == null || row.getAccessToken() == null || row.getAccessToken().trim().isEmpty()) {
            return;
        }
        if (secret == null || !TelegramBot.secret(row.getAccessToken()).equals(secret)) {
            throw new IllegalArgumentException("Telegram webhook secret does not match.");
        }
        TelegramBot.Incoming incoming = TelegramBot.read(body);
        if (incoming == null) {
            return;
        }
        final String token = row.getAccessToken();
        final String chatId = incoming.getChatId();
        customerMessageService.handle(tenant, "tg:" + chatId, incoming.getText(), new ReplySender() {
            @Override
            public void send(String text) {
                sendText(token, chatId, text);
            }
        }, "telegram");
    }

    private void sendText(String botToken, String chatId, String text) {
        String message = text == null ? "" : text;
        if (message.length() > 4000) {
            message = message.substring(0, 4000);
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("chat_id", chatId);
        body.put("text", message);
        try {
            post(botToken, "sendMessage", body);
        } catch (RuntimeException ex) {
            log.warn("Telegram reply failed for chat {}", chatId);
        }
    }

    private JsonNode post(String botToken, String method, Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String raw = http.postForObject("https://api.telegram.org/bot" + botToken + "/" + method,
                new HttpEntity<Map<String, Object>>(body, headers), String.class);
        try {
            return objectMapper.readTree(raw == null ? "{}" : raw);
        } catch (Exception ex) {
            throw new IllegalStateException("Telegram returned an unreadable response.");
        }
    }
}
