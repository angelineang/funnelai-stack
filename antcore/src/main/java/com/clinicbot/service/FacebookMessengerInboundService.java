package com.clinicbot.service;

import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.CustomerMessageService.ReplySender;
import com.clinicbot.service.FacebookMessengerPayload.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class FacebookMessengerInboundService {

    private static final Logger log = LoggerFactory.getLogger(FacebookMessengerInboundService.class);

    private final FacebookMessengerService facebookMessengerService;
    private final CustomerMessageService customerMessageService;
    private final TenantRepository tenantRepository;
    private final TelemetryService telemetryService;
    private final ConversationService conversationService;
    private VoiceNoteService voiceNoteService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setVoiceNoteService(VoiceNoteService voiceNoteService) { this.voiceNoteService = voiceNoteService; }
    /** Per-mid locks: check-then-answer must be atomic or two workers can
     *  both pass hasExternalMessage and reply twice to one message. */
    private final Object[] midLocks = new Object[64];
    {
        for (int i = 0; i < midLocks.length; i++) {
            midLocks[i] = new Object();
        }
    }

    public FacebookMessengerInboundService(FacebookMessengerService facebookMessengerService,
                                           CustomerMessageService customerMessageService,
                                           TenantRepository tenantRepository,
                                           TelemetryService telemetryService,
                                           ConversationService conversationService) {
        this.facebookMessengerService = facebookMessengerService;
        this.customerMessageService = customerMessageService;
        this.tenantRepository = tenantRepository;
        this.telemetryService = telemetryService;
        this.conversationService = conversationService;
    }

    public void handleWebhookPayload(String rawJson) {
        try {
            List<Event> events = FacebookMessengerPayload.parse(rawJson);
            for (int i = 0; i < events.size(); i++) {
                accept(events.get(i));
            }
        } catch (RuntimeException e) {
            // Propagate: InboundQueue releases the dedupe claim and retries.
            // Swallowing here acked the record and kept the seen-key, so the
            // customer's message was lost forever and never showed in Chatbot.
            log.error("Failed handling Facebook Messenger webhook", e);
            throw e;
        }
    }

    private void accept(Event event) {
        CompanyChannel row = facebookMessengerService.findConnectedPage(event.getPageId());
        if (row == null || row.getTenantId() == null) {
            log.warn("Facebook message cannot route; no company owns page {}", event.getPageId());
            telemetryService.recordInbound(TelemetryService.MODULE_MESSENGER, "messenger.inbound_unrouted",
                    event.getPageId(), "{\"error\":\"no company owns this page\"}", null, null, 404);
            throw new IllegalStateException("No company owns Facebook page " + event.getPageId());
        }
        Tenant tenant = tenantRepository.findById(row.getTenantId()).orElse(null);
        if (tenant == null || tenant.getId() == null || !tenant.getId().equals(row.getTenantId())) {
            log.warn("Facebook message cannot route; page {} tenant missing", event.getPageId());
            telemetryService.recordInbound(TelemetryService.MODULE_MESSENGER, "messenger.inbound_unrouted",
                    event.getPageId(), "{\"error\":\"page tenant missing\"}", row.getTenantId(), null, 404);
            throw new IllegalStateException("Facebook page tenant missing for page " + event.getPageId());
        }
        final String token = FacebookMessengerService.sendToken(row);
        final String pageId = FacebookMessengerService.pageId(row);
        String detail = "{\"psid\":\"" + safe(event.getSenderId()) + "\",\"preview\":\""
                + safe(TelemetryService.preview(event.getText(), 160)) + "\"}";
        telemetryService.recordInbound(TelemetryService.MODULE_MESSENGER, "messenger.inbound",
                pageId == null ? event.getPageId() : pageId, detail, tenant.getId(), tenant.getCode(), 200);
        String lockKey = tenant.getId() + ":" + String.valueOf(event.getMessageId());
        Object lock = midLocks[Math.abs(lockKey.hashCode()) % midLocks.length];
        synchronized (lock) {
                // Idempotent upsert: 1-min conversation sync may have imported
                // this mid already (or a webhook retry). Stored once = shown
                // once, and the bot does not answer the same message twice.
                // Sync-imported rows never trigger a reply here.
                if (conversationService.hasExternalMessage(tenant.getId(), event.getMessageId())) {
                    log.info("Messenger mid already stored for tenant {}; skipping duplicate", tenant.getCode());
                    return;
                }
                if (event.isSystem()) {
                    // Missed call / call prompt: system line only. The bot
                    // must not answer Meta's own notices.
                    customerMessageService.storeSystemEvent(tenant, event.getSenderId(),
                            event.getText(), "facebook", event.getMessageId());
                    return;
                }
                if (token == null || pageId == null) {
                    customerMessageService.storeWithoutReply(tenant, event.getSenderId(), event.getText(), "facebook");
                    return;
                }
                final String senderId = event.getSenderId();
                String text = event.getText();
                byte[] voiceBytes = null;
                if ("audio".equals(event.getAttachmentType()) && voiceNoteService != null) {
                    voiceBytes = voiceNoteService.downloadMetaAudio(event.getAttachmentUrl());
                    String heard = voiceBytes == null ? "" : voiceNoteService.transcribe(tenant, voiceBytes, "audio/mp4");
                    if (heard != null && !heard.trim().isEmpty()) text = heard.trim();
                }
                com.clinicbot.service.RagService.AskResult result = customerMessageService.handle(tenant, senderId, text, new ReplySender() {
                    @Override
                    public String send(String reply) {
                        return facebookMessengerService.sendText(pageId, token, senderId, reply);
                    }
                }, "facebook", null, event.getMessageId());
                if (voiceBytes != null && voiceNoteService != null) {
                    voiceNoteService.attachQuestion(tenant, senderId, voiceBytes, "audio/mp4", text);
                    try {
                        if (result != null && result.getAnswer() != null && !result.getAnswer().trim().isEmpty())
                            voiceNoteService.botVoiceReply(tenant, senderId, result.getAnswer());
                    } catch (RuntimeException ex) { log.warn("Bot voice reply failed: {}", ex.getMessage()); }
                }
        }
    }

    private static String safe(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "'");
    }
}
