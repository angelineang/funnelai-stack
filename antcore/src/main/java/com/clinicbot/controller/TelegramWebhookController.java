package com.clinicbot.controller;

import com.clinicbot.service.TelegramInboundService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TelegramWebhookController {

    private final TelegramInboundService telegramInboundService;

    public TelegramWebhookController(TelegramInboundService telegramInboundService) {
        this.telegramInboundService = telegramInboundService;
    }

    /** One company's bot. The secret header must match the token saved for that company. */
    @PostMapping("/webhooks/telegram/{tenantCode}")
    public ResponseEntity<String> inbound(@PathVariable String tenantCode,
                                          @RequestHeader(value = "X-Telegram-Bot-Api-Secret-Token", required = false) String secret,
                                          @RequestBody(required = false) String body) {
        try {
            telegramInboundService.handle(tenantCode, secret, body);
            return ResponseEntity.ok("ok");
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(403).body("rejected");
        }
    }
}
