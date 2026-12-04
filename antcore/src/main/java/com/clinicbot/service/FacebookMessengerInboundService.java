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

    public FacebookMessengerInboundService(FacebookMessengerService facebookMessengerService,
                                           CustomerMessageService customerMessageService,
                                           TenantRepository tenantRepository) {
        this.facebookMessengerService = facebookMessengerService;
        this.customerMessageService = customerMessageService;
        this.tenantRepository = tenantRepository;
    }

    public void handleWebhookPayload(String rawJson) {
        try {
            List<Event> events = FacebookMessengerPayload.parse(rawJson);
            for (int i = 0; i < events.size(); i++) {
                accept(events.get(i));
            }
        } catch (Exception e) {
            log.error("Failed handling Facebook Messenger webhook", e);
        }
    }

    private void accept(Event event) {
        CompanyChannel row = facebookMessengerService.findConnectedPage(event.getPageId());
        if (row == null || row.getTenantId() == null) {
            log.warn("Facebook message ignored; no single company owns page {}", event.getPageId());
            return;
        }
        Tenant tenant = tenantRepository.findById(row.getTenantId()).orElse(null);
        if (tenant == null || tenant.getId() == null || !tenant.getId().equals(row.getTenantId())) {
            log.warn("Facebook message ignored; page {} is not tied to a company", event.getPageId());
            return;
        }
        final String token = FacebookMessengerService.sendToken(row);
        final String pageId = FacebookMessengerService.pageId(row);
        if (token == null || pageId == null) {
            customerMessageService.storeWithoutReply(tenant, event.getSenderId(), event.getText(), "facebook");
            return;
        }
        final String senderId = event.getSenderId();
        customerMessageService.handle(tenant, senderId, event.getText(), new ReplySender() {
            @Override
            public void send(String text) {
                facebookMessengerService.sendText(pageId, token, senderId, text);
            }
        }, "facebook");
    }
}
