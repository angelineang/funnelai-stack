package com.clinicbot.controller;

import com.clinicbot.service.FacebookMessengerInboundService;
import com.clinicbot.service.FacebookMessengerPayload;
import com.clinicbot.service.MetaWhatsAppService;
import com.clinicbot.service.WhatsAppInboundService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/webhooks/meta")
public class MetaWebhookController {

    private final MetaWhatsAppService metaWhatsAppService;
    private final WhatsAppInboundService whatsAppInboundService;
    private final FacebookMessengerInboundService facebookMessengerInboundService;

    public MetaWebhookController(MetaWhatsAppService metaWhatsAppService,
                                 WhatsAppInboundService whatsAppInboundService,
                                 FacebookMessengerInboundService facebookMessengerInboundService) {
        this.metaWhatsAppService = metaWhatsAppService;
        this.whatsAppInboundService = whatsAppInboundService;
        this.facebookMessengerInboundService = facebookMessengerInboundService;
    }

    /** WhatsApp and Facebook Messenger share this callback. Verify token is META_VERIFY_TOKEN. */
    @GetMapping({"/whatsapp", "/messenger"})
    public ResponseEntity<String> verify(@RequestParam(name = "hub.mode", required = false) String mode,
                                         @RequestParam(name = "hub.verify_token", required = false) String token,
                                         @RequestParam(name = "hub.challenge", required = false) String challenge) {
        if (metaWhatsAppService.verifyWebhook(mode, token, challenge)) {
            return ResponseEntity.ok(challenge);
        }
        return ResponseEntity.status(403).body("Verification failed");
    }

    @PostMapping({"/whatsapp", "/messenger"})
    public ResponseEntity<String> inbound(@RequestBody String payload) {
        if (FacebookMessengerPayload.isMessenger(payload)) {
            facebookMessengerInboundService.handleWebhookPayload(payload);
        } else {
            whatsAppInboundService.handleWebhookPayload(payload);
        }
        return ResponseEntity.ok("EVENT_RECEIVED");
    }
}
