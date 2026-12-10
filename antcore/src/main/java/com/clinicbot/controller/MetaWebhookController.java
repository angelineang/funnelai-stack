package com.clinicbot.controller;

import com.clinicbot.service.InboundQueue;
import com.clinicbot.service.MetaWhatsAppService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/webhooks/meta")
public class MetaWebhookController {

    private final MetaWhatsAppService metaWhatsAppService;
    private final InboundQueue inboundQueue;

    public MetaWebhookController(MetaWhatsAppService metaWhatsAppService,
                                 InboundQueue inboundQueue) {
        this.metaWhatsAppService = metaWhatsAppService;
        this.inboundQueue = inboundQueue;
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
        if (!inboundQueue.offer(payload)) {
            inboundQueue.handleNow(payload);
        }
        return ResponseEntity.ok("EVENT_RECEIVED");
    }
}
