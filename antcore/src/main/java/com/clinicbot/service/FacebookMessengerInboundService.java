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

    public FacebookMessengerInboundService(FacebookMessengerService facebookMessengerService,
                                           CustomerMessageService customerMessageService,
                                           TenantRepository tenantRepository,
                                           TelemetryService telemetryService) {
        this.facebookMessengerService = facebookMessengerService;
        this.customerMessageService = customerMessageService;
        this.tenantRepository = tenantRepository;
        this.telemetryService = telemetryService;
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
        if (token == null || pageId == null) {
            customerMessageService.storeWithoutReply(tenant, event.getSenderId(), event.getText(), "facebook");
            return;
        }
        final String senderId = event.getSenderId();
        customerMessageService.handle(tenant, senderId, event.getText(), new ReplySender() {
            @Override
            public String send(String text) {
                return facebookMessengerService.sendText(pageId, token, senderId, text);
            }
        }, "facebook");
    }

    private static String safe(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "'");
    }
}
