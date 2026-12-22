package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.List;

/**
 * Messenger Send API for the page token saved when that company connected Facebook.
 * A missing connection is not filled from META_PAGE_ACCESS_TOKEN.
 */
@Service
public class FacebookMessengerService {

    private static final Logger log = LoggerFactory.getLogger(FacebookMessengerService.class);

    private final RestTemplate restTemplate;
    private final MetaProperties metaProperties;
    private final AppProperties appProperties;
    private final CompanyChannelRepository channels;
    private final TelemetryService telemetryService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public FacebookMessengerService(RestTemplate restTemplate,
                                    MetaProperties metaProperties,
                                    AppProperties appProperties,
                                    CompanyChannelRepository channels,
                                    TelemetryService telemetryService) {
        this.restTemplate = restTemplate;
        this.metaProperties = metaProperties;
        this.appProperties = appProperties;
        this.channels = channels;
        this.telemetryService = telemetryService;
    }

    /**
     * The one Facebook row for this page. Two companies with the same page id are not chosen between.
     */
    public CompanyChannel findConnectedPage(String pageId) {
        String id = pageId == null ? "" : pageId.trim();
        if (id.isEmpty()) {
            return null;
        }
        List<CompanyChannel> byPage = channels.findByPlatformAndPageId("facebook", id);
        if (byPage.size() > 1) {
            return null;
        }
        if (byPage.size() == 1) {
            return byPage.get(0);
        }
        List<CompanyChannel> byAccount = channels.findByPlatformAndAccountId("facebook", id);
        if (byAccount.size() != 1) {
            return null;
        }
        return byAccount.get(0);
    }

    public CompanyChannel channelFor(Tenant tenant) {
        if (tenant == null || tenant.getId() == null) {
            return null;
        }
        CompanyChannel row = channels.findByTenantIdAndPlatform(tenant.getId(), "facebook").orElse(null);
        if (row == null || row.getTenantId() == null || !tenant.getId().equals(row.getTenantId())) {
            return null;
        }
        return row;
    }

    /** Page id saved for this company. An ad account id is not a Messenger page. */
    public static String pageId(CompanyChannel row) {
        if (row == null || !"facebook".equals(row.getPlatform())) {
            return null;
        }
        String page = usable(row.getPageId());
        if (page != null) {
            return page;
        }
        String account = usable(row.getAccountId());
        if (account != null && !account.startsWith("act_")) {
            return account;
        }
        return null;
    }

    /**
     * Page access token saved at connect. The user token is used only when that row's account is the page itself.
     */
    public static String sendToken(CompanyChannel row) {
        if (row == null || !"facebook".equals(row.getPlatform())) {
            return null;
        }
        String pageToken = usable(row.getPageAccessToken());
        if (pageToken != null) {
            return pageToken;
        }
        String page = pageId(row);
        String account = usable(row.getAccountId());
        if (page != null && page.equals(account)) {
            return usable(row.getAccessToken());
        }
        return null;
    }

    /** Instagram DM reply via the linked Page messages endpoint (IGSID recipient). */
    public void sendToInstagram(Tenant tenant, String igsid, String text) {
        CompanyChannel row = tenant == null || tenant.getId() == null ? null
                : channels.findByTenantIdAndPlatform(tenant.getId(), "instagram").orElse(null);
        String page = row == null ? null : usable(row.getPageId());
        String token = row == null ? null : usable(row.getPageAccessToken());
        if (token == null && row != null) {
            token = usable(row.getAccessToken());
        }
        if (page == null || token == null) {
            // Fall back to the Facebook Page row: same Page, same Send API.
            CompanyChannel fb = channelFor(tenant);
            page = pageId(fb);
            token = sendToken(fb);
        }
        if (token == null || page == null) {
            throw new IllegalStateException(
                    "Instagram is not connected. Connect Instagram as the Page admin (Darryl for Nuvo) first.");
        }
        sendText(page, token, igsid, text, "RESPONSE", null);
    }

    public void sendToCompany(Tenant tenant, String psid, String text) {
        CompanyChannel row = channelFor(tenant);
        String token = sendToken(row);
        String page = pageId(row);
        if (token == null || page == null) {
            throw new IllegalStateException("Facebook is not connected");
        }
        sendText(page, token, psid, text, "RESPONSE", null);
    }

    /** Appointment reminder. Meta allows this tag outside the 24-hour reply window. */
    public void sendEventUpdate(Tenant tenant, String psid, String text) {
        CompanyChannel row = channelFor(tenant);
        String token = sendToken(row);
        String page = pageId(row);
        if (token == null || page == null) {
            throw new IllegalStateException("Facebook is not connected");
        }
        sendText(page, token, psid, text, "MESSAGE_TAG", "CONFIRMED_EVENT_UPDATE");
    }

    public void sendText(String pageId, String pageAccessToken, String psid, String text) {
        sendText(pageId, pageAccessToken, psid, text, "RESPONSE", null);
    }

    private void sendText(String pageId, String pageAccessToken, String psid, String text,
                          String messagingType, String tag) {
        CompanyChannel linked = findConnectedPage(pageId);
        Long tenantId = linked == null ? null : linked.getTenantId();
        String detail = "{\"psid\":\"" + safe(psid) + "\",\"preview\":\""
                + safe(TelemetryService.preview(text, 160)) + "\"}";
        if (pageAccessToken == null || pageAccessToken.trim().isEmpty() || "changeme".equalsIgnoreCase(pageAccessToken.trim())) {
            telemetryService.recordOutbound(TelemetryService.MODULE_MESSENGER, "messenger.sendText",
                    pageId, "{\"error\":\"Facebook is not connected\"}", tenantId, null, 500);
            throw new IllegalStateException("Facebook is not connected");
        }
        if (appProperties.getMockMeta().isEnabled()) {
            log.info("[MOCK META] Messenger send to {} via page {}: {}", psid, pageId, text);
            telemetryService.recordOutbound(TelemetryService.MODULE_MESSENGER, "messenger.sendText",
                    "mock:" + pageId, detail + ",\"mock\":true", tenantId, null, 200);
            return;
        }
        try {
            String url = metaProperties.getWhatsapp().getApiBase() + "/" + pageId + "/messages";
            ObjectNode body = objectMapper.createObjectNode();
            ObjectNode recipient = body.putObject("recipient");
            recipient.put("id", psid);
            body.put("messaging_type", messagingType == null ? "RESPONSE" : messagingType);
            if (tag != null && !tag.isEmpty()) {
                body.put("tag", tag);
            }
            ObjectNode message = body.putObject("message");
            message.put("text", text == null ? "" : text);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(pageAccessToken.trim());
            restTemplate.exchange(url, HttpMethod.POST, new HttpEntity<String>(body.toString(), headers), String.class);
            telemetryService.recordOutbound(TelemetryService.MODULE_MESSENGER, "messenger.sendText",
                    pageId, detail, tenantId, null, 200);
        } catch (RuntimeException e) {
            log.error("Failed to send Messenger message", e);
            telemetryService.recordOutbound(TelemetryService.MODULE_MESSENGER, "messenger.sendText",
                    pageId, "{\"error\":\"" + safe(e.getMessage()) + "\"}", tenantId, null, 500);
            throw new IllegalStateException("Messenger send failed", e);
        }
    }

    private static String safe(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "'");
    }

    private static String usable(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || "changeme".equalsIgnoreCase(trimmed)) {
            return null;
        }
        return trimmed;
    }
}
