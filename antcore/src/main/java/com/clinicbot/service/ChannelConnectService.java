package com.clinicbot.service;

import com.clinicbot.config.ChannelProperties;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Each company signs in to its own Facebook, TikTok, or Xiaohongshu account.
 * The platform app id lives in the server env. The business token stays on that company.
 */
@Service
public class ChannelConnectService {

    private static final long STATE_MS = 10L * 60L * 1000L;

    private final ChannelProperties properties;
    private final CompanyChannelRepository channels;
    private final TenantRepository tenants;
    private final ObjectMapper objectMapper;
    private final RestTemplate http;
    private final ConcurrentHashMap<String, Pending> pending = new ConcurrentHashMap<String, Pending>();

    public ChannelConnectService(ChannelProperties properties,
                                 CompanyChannelRepository channels,
                                 TenantRepository tenants,
                                 ObjectMapper objectMapper) {
        this.properties = properties;
        this.channels = channels;
        this.tenants = tenants;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(8000);
        factory.setReadTimeout(12000);
        this.http = new RestTemplate(factory);
    }

    public Map<String, Object> start(Tenant tenant, String platform) {
        String kind = normalize(platform);
        requireApp(kind);
        String state = UUID.randomUUID().toString().replace("-", "");
        pending.put(state, new Pending(tenant.getCode(), kind, System.currentTimeMillis()));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("url", authorizeUrl(kind, state));
        return out;
    }

    /** Browser redirect from the business login. Returns the portal URL to open next. */
    @Transactional
    public String finish(String platform, String code, String state) {
        String kind = normalize(platform);
        Pending row = pending.remove(state == null ? "" : state);
        if (row == null || !kind.equals(row.platform) || System.currentTimeMillis() - row.created > STATE_MS) {
            return portalRedirect(kind, "failed");
        }
        if (code == null || code.trim().isEmpty()) {
            return portalRedirect(kind, "failed");
        }
        Tenant tenant = tenants.findByCode(row.tenantCode).orElse(null);
        if (tenant == null) {
            return portalRedirect(kind, "failed");
        }
        try {
            CompanyChannel saved = channels.findByTenantIdAndPlatform(tenant.getId(), kind).orElse(new CompanyChannel());
            saved.setTenantId(tenant.getId());
            saved.setPlatform(kind);
            fillAccount(saved, code.trim());
            pull(saved);
            channels.save(saved);
            return portalRedirect(kind, "connected");
        } catch (RuntimeException ex) {
            return portalRedirect(kind, "failed");
        }
    }

    @Transactional
    public List<CompanyChannel> fresh(Long tenantId) {
        List<CompanyChannel> rows = channels.findByTenantId(tenantId);
        for (CompanyChannel row : rows) {
            if (row.getSyncedAt() == null || row.getSyncedAt().isBefore(Instant.now().minusSeconds(3600))) {
                try {
                    pull(row);
                    channels.save(row);
                } catch (RuntimeException ignored) {
                    // Keep the last saved numbers when the network call fails.
                }
            }
        }
        return rows;
    }

    private void fillAccount(CompanyChannel row, String code) {
        if ("facebook".equals(row.getPlatform())) {
            String token = facebookToken(code);
            JsonNode account = facebookAccount(token);
            row.setAccessToken(token);
            row.setAccountId(text(account, "id"));
            row.setAccountName(text(account, "name"));
            return;
        }
        if ("tiktok".equals(row.getPlatform())) {
            JsonNode token = tiktokToken(code);
            row.setAccessToken(text(token, "access_token"));
            JsonNode ids = token.path("advertiser_ids");
            String advertiser = ids.isArray() && ids.size() > 0 ? ids.get(0).asText("") : "";
            row.setAccountId(advertiser);
            row.setAccountName(advertiser.isEmpty() ? "TikTok Ads" : "TikTok " + advertiser);
            return;
        }
        JsonNode token = xhsToken(code);
        row.setAccessToken(text(token, "access_token"));
        row.setAccountId(text(token, "advertiser_id"));
        String name = text(token, "advertiser_name");
        row.setAccountName(name.isEmpty() ? "Xiaohongshu" : name);
    }

    private String facebookToken(String code) {
        String url = "https://graph.facebook.com/v21.0/oauth/access_token?client_id=" + enc(properties.getFacebookAppId())
                + "&redirect_uri=" + enc(redirect("facebook"))
                + "&client_secret=" + enc(properties.getFacebookAppSecret())
                + "&code=" + enc(code);
        String token = text(get(url), "access_token");
        if (token.isEmpty()) {
            throw new IllegalStateException("Facebook did not return a token.");
        }
        return token;
    }

    private JsonNode facebookAccount(String token) {
        JsonNode ads = first(get("https://graph.facebook.com/v21.0/me/adaccounts?fields=id,name,account_id&access_token=" + enc(token)));
        if (ads != null) {
            return ads;
        }
        JsonNode page = first(get("https://graph.facebook.com/v21.0/me/accounts?fields=id,name&access_token=" + enc(token)));
        if (page != null) {
            return page;
        }
        throw new IllegalStateException("No Facebook business page or ad account was returned.");
    }

    private JsonNode tiktokToken(String code) {
        Map<String, String> body = new LinkedHashMap<String, String>();
        body.put("app_id", properties.getTiktokAppId());
        body.put("secret", properties.getTiktokAppSecret());
        body.put("auth_code", code);
        JsonNode data = postJson("https://business-api.tiktok.com/open_api/v1.3/oauth2/access_token/", body).path("data");
        if (text(data, "access_token").isEmpty()) {
            throw new IllegalStateException("TikTok did not return a token.");
        }
        return data;
    }

    private JsonNode xhsToken(String code) {
        Map<String, String> body = new LinkedHashMap<String, String>();
        body.put("app_id", properties.getXhsAppId());
        body.put("secret", properties.getXhsAppSecret());
        body.put("auth_code", code);
        JsonNode root = postJson("https://adapi.xiaohongshu.com/api/open/oauth2/access_token", body);
        JsonNode data = root.has("data") ? root.path("data") : root;
        if (text(data, "access_token").isEmpty()) {
            throw new IllegalStateException("Xiaohongshu did not return a token.");
        }
        return data;
    }

    private void pull(CompanyChannel row) {
        if (row.getAccessToken() == null || row.getAccessToken().isEmpty() || row.getAccountId() == null || row.getAccountId().isEmpty()) {
            row.setSyncedAt(Instant.now());
            return;
        }
        if ("facebook".equals(row.getPlatform())) {
            pullFacebook(row);
        } else if ("tiktok".equals(row.getPlatform())) {
            pullTikTok(row);
        }
        row.setSyncedAt(Instant.now());
    }

    private void pullFacebook(CompanyChannel row) {
        String id = row.getAccountId();
        if (id.startsWith("act_")) {
            JsonNode data = first(get("https://graph.facebook.com/v21.0/" + enc(id)
                    + "/insights?fields=reach,impressions,clicks,ctr,spend&date_preset=last_30d&access_token="
                    + enc(row.getAccessToken())));
            if (data == null) {
                return;
            }
            row.setReachCount(Long.valueOf(data.path("reach").asLong(0)));
            row.setImpressionCount(Long.valueOf(data.path("impressions").asLong(0)));
            row.setClickCount(Long.valueOf(data.path("clicks").asLong(0)));
            row.setSpendAmount(Double.valueOf(data.path("spend").asDouble(0)));
            return;
        }
        JsonNode data = get("https://graph.facebook.com/v21.0/" + enc(id)
                + "/insights?metric=page_impressions,page_post_engagements&period=days_28&access_token="
                + enc(row.getAccessToken())).path("data");
        long impressions = 0;
        long engagements = 0;
        if (data.isArray()) {
            for (JsonNode metric : data) {
                long total = 0;
                JsonNode values = metric.path("values");
                if (values.isArray()) {
                    for (JsonNode value : values) {
                        total += value.path("value").asLong(0);
                    }
                }
                if ("page_impressions".equals(metric.path("name").asText(""))) {
                    impressions = total;
                }
                if ("page_post_engagements".equals(metric.path("name").asText(""))) {
                    engagements = total;
                }
            }
        }
        row.setImpressionCount(Long.valueOf(impressions));
        row.setReachCount(Long.valueOf(impressions));
        row.setClickCount(Long.valueOf(engagements));
    }

    private void pullTikTok(CompanyChannel row) {
        String url = "https://business-api.tiktok.com/open_api/v1.3/report/integrated/get/?advertiser_id="
                + enc(row.getAccountId())
                + "&report_type=BASIC&data_level=AUCTION_ADVERTISER&dimensions=[%22advertiser_id%22]"
                + "&metrics=[%22impressions%22,%22clicks%22,%22spend%22,%22reach%22]";
        HttpHeaders headers = new HttpHeaders();
        headers.set("Access-Token", row.getAccessToken());
        ResponseEntity<String> response = http.exchange(url, HttpMethod.GET, new HttpEntity<String>(headers), String.class);
        JsonNode list = read(response.getBody()).path("data").path("list");
        if (!list.isArray() || list.size() == 0) {
            return;
        }
        JsonNode metrics = list.get(0).path("metrics");
        row.setImpressionCount(Long.valueOf(metrics.path("impressions").asLong(0)));
        row.setClickCount(Long.valueOf(metrics.path("clicks").asLong(0)));
        row.setReachCount(Long.valueOf(metrics.path("reach").asLong(metrics.path("impressions").asLong(0))));
        row.setSpendAmount(Double.valueOf(metrics.path("spend").asDouble(0)));
    }

    private String authorizeUrl(String platform, String state) {
        if ("facebook".equals(platform)) {
            return "https://www.facebook.com/v21.0/dialog/oauth?client_id=" + enc(properties.getFacebookAppId())
                    + "&redirect_uri=" + enc(redirect(platform))
                    + "&state=" + enc(state)
                    + "&scope=" + enc("ads_read,business_management,pages_show_list,pages_read_engagement");
        }
        if ("tiktok".equals(platform)) {
            return "https://business-api.tiktok.com/portal/auth?app_id=" + enc(properties.getTiktokAppId())
                    + "&redirect_uri=" + enc(redirect(platform))
                    + "&state=" + enc(state);
        }
        return "https://ad.xiaohongshu.com/aurora/openApiAuth?appId=" + enc(properties.getXhsAppId())
                + "&redirectUri=" + enc(redirect(platform))
                + "&state=" + enc(state)
                + "&scope=" + enc("[\"report_service\"]");
    }

    private void requireApp(String platform) {
        if ("facebook".equals(platform) && blank(properties.getFacebookAppId())) {
            throw new IllegalArgumentException("Facebook login needs META_APP_ID on the server.");
        }
        if ("tiktok".equals(platform) && blank(properties.getTiktokAppId())) {
            throw new IllegalArgumentException("TikTok login needs TIKTOK_APP_ID on the server.");
        }
        if ("xhs".equals(platform) && blank(properties.getXhsAppId())) {
            throw new IllegalArgumentException("Xiaohongshu login needs XHS_APP_ID on the server.");
        }
    }

    private String redirect(String platform) {
        return base() + "/api/channels/callback/" + platform;
    }

    private String portalRedirect(String platform, String result) {
        return base() + "/login?channel=" + platform + "&result=" + result;
    }

    private String base() {
        String base = properties.getPublicBaseUrl() == null ? "https://antcore.ai" : properties.getPublicBaseUrl().trim();
        if (base.endsWith("/")) {
            return base.substring(0, base.length() - 1);
        }
        return base;
    }

    private JsonNode get(String url) {
        return read(http.getForObject(url, String.class));
    }

    private JsonNode postJson(String url, Map<String, String> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> response = http.postForEntity(url, new HttpEntity<Map<String, String>>(body, headers), String.class);
        return read(response.getBody());
    }

    private JsonNode read(String raw) {
        try {
            return objectMapper.readTree(raw == null ? "{}" : raw);
        } catch (Exception ex) {
            throw new IllegalStateException("The channel returned an unreadable response.");
        }
    }

    private static JsonNode first(JsonNode root) {
        JsonNode data = root == null ? null : root.path("data");
        if (data != null && data.isArray() && data.size() > 0) {
            return data.get(0);
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.path(field).isMissingNode() || node.path(field).isNull()) {
            return "";
        }
        return node.path(field).asText("");
    }

    static String normalize(String platform) {
        String value = platform == null ? "" : platform.trim().toLowerCase();
        if ("facebook".equals(value) || "tiktok".equals(value) || "xhs".equals(value)) {
            return value;
        }
        throw new IllegalArgumentException("Choose Facebook, TikTok, or Xiaohongshu.");
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty() || "changeme".equals(value.trim());
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException ex) {
            return "";
        }
    }

    private static final class Pending {
        private final String tenantCode;
        private final String platform;
        private final long created;

        private Pending(String tenantCode, String platform, long created) {
            this.tenantCode = tenantCode;
            this.platform = platform;
            this.created = created;
        }
    }
}
