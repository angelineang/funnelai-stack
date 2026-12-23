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
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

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
        if (!byPage.isEmpty()) {
            return bestRow(byPage, id);
        }
        List<CompanyChannel> byAccount = channels.findByPlatformAndAccountId("facebook", id);
        if (byAccount.isEmpty()) {
            return null;
        }
        return bestRow(byAccount, id);
    }

    /**
     * Same Page connected under more than one tenant (e.g. demo + live) must not
     * silently drop Messenger inbound. Prefer a row with a usable Page token and
     * login, then the most recently synced / newest row, and log the conflict.
     */
    static CompanyChannel bestRow(List<CompanyChannel> rows, String pageId) {
        CompanyChannel best = null;
        for (CompanyChannel row : rows) {
            if (row == null || row.getTenantId() == null) {
                continue;
            }
            if (best == null || score(row) > score(best)
                    || (score(row) == score(best) && newer(row, best))) {
                best = row;
            }
        }
        if (rows.size() > 1 && best != null) {
            log.warn("Facebook page {} connected under {} tenants; routing Messenger inbound to tenant {} "
                    + "(disconnect the Page from the other tenant to silence this)", pageId, rows.size(),
                    best.getTenantId());
        }
        return best;
    }

    private static int score(CompanyChannel row) {
        int score = 0;
        if (sendToken(row) != null) {
            score += 4;
        }
        if (row.hasLogin()) {
            score += 2;
        }
        if (usable(row.getPageAccessToken()) != null) {
            score += 1;
        }
        return score;
    }

    private static boolean newer(CompanyChannel a, CompanyChannel b) {
        if (a.getSyncedAt() != null && b.getSyncedAt() != null
                && !a.getSyncedAt().equals(b.getSyncedAt())) {
            return a.getSyncedAt().isAfter(b.getSyncedAt());
        }
        long ai = a.getId() == null ? 0L : a.getId().longValue();
        long bi = b.getId() == null ? 0L : b.getId().longValue();
        return ai > bi;
    }

    /**
     * Re-assert the Page webhook subscription (all fields in ONE call; a second
     * subscribed_apps POST replaces the field list). Called on every Facebook
     * sync so a lost/overwritten subscription self-heals within 10 minutes
     * instead of Messenger inbound silently stopping until reconnect.
     * Returns "ok", "skipped" (mock/no token) or a sanitised error.
     */
    public String ensurePageSubscription(CompanyChannel row) {
        String page = pageId(row);
        String token = sendToken(row);
        if (page == null || token == null || appProperties.getMockMeta().isEnabled()) {
            return "skipped";
        }
        String fields = "messages,messaging_postbacks,message_deliveries,message_reads,message_echoes,leadgen";
        try {
            postSubscription(page, token, fields);
            return "ok";
        } catch (RuntimeException ex) {
            try {
                postSubscription(page, token,
                        "messages,messaging_postbacks,message_deliveries,message_reads,message_echoes");
                return "ok";
            } catch (RuntimeException retry) {
                String reason = retry.getMessage() == null ? "subscription failed" : retry.getMessage();
                log.warn("Messenger page subscription failed for page {}: {}", page, reason);
                telemetryService.recordEvent(TelemetryService.MODULE_MESSENGER, "messenger.subscribe_failed",
                        page, "{\"error\":\"" + safe(reason) + "\"}",
                        row.getTenantId(), null, 500);
                return "failed: " + reason;
            }
        }
    }

    private void postSubscription(String page, String token, String fields) {
        String url = "https://graph.facebook.com/v21.0/" + page
                + "/subscribed_apps?subscribed_fields=" + fields + "&access_token=" + token;
        restTemplate.postForObject(url, null, String.class);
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
    public String sendToInstagram(Tenant tenant, String igsid, String text) {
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
        return sendText(page, token, igsid, text, "RESPONSE", null);
    }

    /** Business Suite Messenger inbox link for this tenant's Page, or null when not connected. */
    public String businessSuiteInboxUrl(Tenant tenant) {
        String page = pageId(channelFor(tenant));
        if (page == null) {
            return null;
        }
        return "https://business.facebook.com/latest/inbox/messenger?asset_id=" + page;
    }

    /**
     * Best-effort Graph profile picture for a Messenger PSID. Meta only returns
     * profile_pic with Advanced Access / Business Asset User Profile Access;
     * any failure returns null and the portal shows initials instead.
     */
    public String profilePicUrl(Tenant tenant, String psid) {
        CompanyChannel row = channelFor(tenant);
        String token = sendToken(row);
        String id = psid == null ? "" : psid.trim();
        if (token == null || id.isEmpty() || !id.matches("[0-9]{5,25}")) {
            return null;
        }
        try {
            String url = "https://graph.facebook.com/v21.0/" + id
                    + "?fields=profile_pic&access_token=" + token;
            String body = restTemplate.getForObject(url, String.class);
            if (body == null) {
                return null;
            }
            String pic = objectMapper.readTree(body).path("profile_pic").asText("").trim();
            return pic.startsWith("https://") ? pic : null;
        } catch (Exception ex) {
            log.debug("Messenger profile_pic unavailable: {}", ex.getMessage());
            return null;
        }
    }

    public String sendToCompany(Tenant tenant, String psid, String text) {
        CompanyChannel row = channelFor(tenant);
        String token = sendToken(row);
        String page = pageId(row);
        if (token == null || page == null) {
            throw new IllegalStateException("Facebook is not connected");
        }
        requireMessagingScope(row);
        return sendText(page, token, psid, text, "RESPONSE", null);
    }

    /** Appointment reminder. Meta allows this tag outside the 24-hour reply window. */
    public String sendEventUpdate(Tenant tenant, String psid, String text) {
        CompanyChannel row = channelFor(tenant);
        String token = sendToken(row);
        String page = pageId(row);
        if (token == null || page == null) {
            throw new IllegalStateException("Facebook is not connected");
        }
        requireMessagingScope(row);
        return sendText(page, token, psid, text, "MESSAGE_TAG", "CONFIRMED_EVENT_UPDATE");
    }

    public String sendAudioToCompany(Tenant tenant, String psid, byte[] bytes, String mime) {
        CompanyChannel row = channelFor(tenant);
        String token = sendToken(row); String page = pageId(row);
        if (token == null || page == null) throw new IllegalStateException("Facebook is not connected");
        requireMessagingScope(row);
        return sendAudio(page, token, psid, bytes, mime);
    }

    public String sendAudioToInstagram(Tenant tenant, String igsid, byte[] bytes, String mime) {
        CompanyChannel row = tenant == null || tenant.getId() == null ? null
                : channels.findByTenantIdAndPlatform(tenant.getId(), "instagram").orElse(null);
        String page = row == null ? null : usable(row.getPageId());
        String token = row == null ? null : usable(row.getPageAccessToken());
        if (token == null && row != null) token = usable(row.getAccessToken());
        if (page == null || token == null) {
            CompanyChannel fb = channelFor(tenant);
            page = pageId(fb); token = sendToken(fb);
        }
        if (token == null || page == null) throw new IllegalStateException("Instagram is not connected");
        return sendAudio(page, token, igsid, bytes, mime);
    }

    private String sendAudio(String pageId, String token, String psid, byte[] bytes, String mime) {
        if (appProperties.getMockMeta().isEnabled()) return "mock";
        String type = mime == null || mime.trim().isEmpty() ? "audio/mpeg" : mime.trim();
        String filename = type.contains("ogg") ? "voice.ogg" : type.contains("mp4") || type.contains("m4a") ? "voice.m4a"
                : type.contains("webm") ? "voice.webm" : "voice.mp3";
        try {
            ByteArrayResource file = new ByteArrayResource(bytes) {
                @Override public String getFilename() { return filename; }
            };
            MultiValueMap<String, Object> form = new LinkedMultiValueMap<String, Object>();
            form.add("message", "{\"attachment\":{\"type\":\"audio\",\"payload\":{\"is_reusable\":true}}}");
            form.add("filedata", file);
            HttpHeaders uploadHeaders = new HttpHeaders();
            uploadHeaders.setContentType(MediaType.MULTIPART_FORM_DATA);
            uploadHeaders.setBearerAuth(token.trim());
            String uploadUrl = metaProperties.getWhatsapp().getApiBase() + "/me/message_attachments";
            String uploaded = restTemplate.exchange(uploadUrl, HttpMethod.POST,
                    new HttpEntity<MultiValueMap<String, Object>>(form, uploadHeaders), String.class).getBody();
            String attachmentId = objectMapper.readTree(uploaded == null ? "{}" : uploaded).path("attachment_id").asText("");
            if (attachmentId.isEmpty()) throw new IllegalStateException("Messenger voice upload failed");
            ObjectNode body = objectMapper.createObjectNode();
            body.putObject("recipient").put("id", psid);
            body.put("messaging_type", "RESPONSE");
            ObjectNode attachment = body.putObject("message").putObject("attachment");
            attachment.put("type", "audio");
            attachment.putObject("payload").put("attachment_id", attachmentId);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(token.trim());
            String url = metaProperties.getWhatsapp().getApiBase() + "/me/messages";
            String response = restTemplate.exchange(url, HttpMethod.POST,
                    new HttpEntity<String>(body.toString(), headers), String.class).getBody();
            return objectMapper.readTree(response == null ? "{}" : response).path("message_id").asText("");
        } catch (RuntimeException e) {
            throw new IllegalStateException("Messenger voice send failed: " + metaError(e), e);
        } catch (Exception e) {
            throw new IllegalStateException("Messenger voice send failed", e);
        }
    }

    public String sendText(String pageId, String pageAccessToken, String psid, String text) {
        return sendText(pageId, pageAccessToken, psid, text, "RESPONSE", null);
    }

    /** Only block when the granted-scope list proves pages_messaging was not granted. */
    static void requireMessagingScope(CompanyChannel row) {
        String granted = row == null ? null : row.getGrantedScopes();
        if (granted != null && !granted.trim().isEmpty()
                && !("," + granted + ",").contains(",pages_messaging,")) {
            throw new IllegalStateException(
                    "pages_messaging was not granted. Disconnect Facebook and reconnect as the Page admin, granting Messenger permissions.");
        }
    }

    private String sendText(String pageId, String pageAccessToken, String psid, String text,
                          String messagingType, String tag) {
        CompanyChannel linked = findConnectedPage(pageId);
        Long tenantId = linked == null ? null : linked.getTenantId();
        String detail = "{\"preview\":\""
                + safe(TelemetryService.preview(text, 160)) + "\"}";
        if (pageAccessToken == null || pageAccessToken.trim().isEmpty() || "changeme".equalsIgnoreCase(pageAccessToken.trim())) {
            telemetryService.recordOutbound(TelemetryService.MODULE_MESSENGER, "messenger.sendText",
                    pageId, "{\"error\":\"Facebook is not connected\"}", tenantId, null, 500);
            throw new IllegalStateException("Facebook is not connected");
        }
        if (appProperties.getMockMeta().isEnabled()) {
            log.warn("[MOCK META] Messenger reply NOT delivered (APP_MOCK_META=true) via page {}", pageId);
            telemetryService.recordOutbound(TelemetryService.MODULE_MESSENGER, "messenger.sendText",
                    "mock:" + pageId, detail + ",\"mock\":true", tenantId, null, 200);
            return "mock";
        }
        try {
            String url = metaProperties.getWhatsapp().getApiBase() + "/me/messages";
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
            String response = restTemplate.exchange(url, HttpMethod.POST,
                    new HttpEntity<String>(body.toString(), headers), String.class).getBody();
            String messageId = "";
            try {
                messageId = objectMapper.readTree(response == null ? "{}" : response)
                        .path("message_id").asText("");
            } catch (Exception ignored) {
                // A 2xx without a parseable body still counts as accepted by Meta.
            }
            telemetryService.recordOutbound(TelemetryService.MODULE_MESSENGER, "messenger.sendText",
                    pageId, detail, tenantId, null, 200);
            return messageId;
        } catch (RuntimeException e) {
            String reason = metaError(e);
            log.error("Failed to send Messenger message: {}", reason);
            telemetryService.recordOutbound(TelemetryService.MODULE_MESSENGER, "messenger.sendText",
                    pageId, "{\"error\":\"" + safe(reason) + "\"}", tenantId, null, 500);
            throw new IllegalStateException("Messenger send failed: " + reason, e);
        }
    }

    /** Meta error message/code/subcode from a Graph error body, token-free. */
    static String metaError(RuntimeException e) {
        if (e instanceof HttpStatusCodeException) {
            HttpStatusCodeException http = (HttpStatusCodeException) e;
            try {
                com.fasterxml.jackson.databind.JsonNode err = new ObjectMapper()
                        .readTree(http.getResponseBodyAsString()).path("error");
                String msg = err.path("message").asText("");
                if (!msg.isEmpty()) {
                    StringBuilder out = new StringBuilder(msg);
                    if (err.has("code")) {
                        out.append(" (code ").append(err.path("code").asText());
                        if (err.has("error_subcode")) {
                            out.append("/").append(err.path("error_subcode").asText());
                        }
                        out.append(")");
                    }
                    return out.toString();
                }
            } catch (Exception ignored) {
                // fall through to status line
            }
            return "Meta HTTP " + http.getStatusCode().value();
        }
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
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
