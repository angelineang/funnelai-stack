package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.GoogleProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.net.URLEncoder;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Google Search Console (SEO) per company, read-only.
 *
 * OAuth reuses the platform Google client (GOOGLE_CLIENT_ID/SECRET) and the
 * existing redirect URI (/api/oauth/google/callback) with state
 * "gsc:{tenantId}", requesting ONLY webmasters.readonly. Tokens are
 * AES-256-GCM encrypted at rest (ModelKeyCrypto), never logged or returned.
 * Separate from the legacy Google token and Google Calendar tokens, so
 * connecting/disconnecting SEO never breaks those.
 *
 * Data syncs into a DB cache (daily + manual Refresh); Analytics reads the
 * cache and never calls Google on page load. No numbers are invented.
 */
@Service
public class GoogleSearchConsoleService {

    private static final Logger log = LoggerFactory.getLogger(GoogleSearchConsoleService.class);
    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String API = "https://searchconsole.googleapis.com/webmasters/v3";
    public static final String SCOPE = "https://www.googleapis.com/auth/webmasters.readonly";
    public static final String STATE_PREFIX = "gsc:";
    static final String RECONNECT_MESSAGE =
            "Google Search Console access expired or was revoked — please reconnect.";

    private final GoogleProperties googleProperties;
    private final AppProperties appProperties;
    private final TenantRepository tenantRepository;
    private final ModelKeyCrypto crypto;
    private final RestTemplate restTemplate;
    private final ObjectMapper mapper = new ObjectMapper();

    public GoogleSearchConsoleService(GoogleProperties googleProperties, AppProperties appProperties,
                                      TenantRepository tenantRepository, ModelKeyCrypto crypto,
                                      RestTemplate restTemplate) {
        this.googleProperties = googleProperties;
        this.appProperties = appProperties;
        this.tenantRepository = tenantRepository;
        this.crypto = crypto;
        this.restTemplate = restTemplate;
    }

    public boolean configured() {
        return notBlank(googleProperties.getClientId()) && notBlank(googleProperties.getClientSecret());
    }

    public boolean connected(Tenant tenant) {
        return tenant != null && notBlank(tenant.getGscRefreshToken());
    }

    public String buildAuthUrl(Tenant tenant) {
        if (!configured()) return null;
        try {
            return AUTH_URL
                    + "?client_id=" + enc(googleProperties.getClientId())
                    + "&redirect_uri=" + enc(redirectUri())
                    + "&response_type=code"
                    + "&scope=" + enc(SCOPE + " " + GoogleAccountInfo.IDENTITY_SCOPES)
                    + "&access_type=offline&prompt=consent"
                    + "&state=" + enc(STATE_PREFIX + tenant.getId());
        } catch (Exception e) {
            throw new RuntimeException("Failed to build Google Search Console auth URL", e);
        }
    }

    @Transactional
    public Tenant handleCallback(String code, Long tenantId) {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<String, String>();
        params.add("code", code);
        params.add("client_id", googleProperties.getClientId());
        params.add("client_secret", googleProperties.getClientSecret());
        params.add("redirect_uri", redirectUri());
        params.add("grant_type", "authorization_code");
        Map<String, Object> resp = postForm(TOKEN_URL, params);
        if (resp == null || resp.get("access_token") == null) {
            throw new RuntimeException("Failed to exchange Google Search Console code for tokens");
        }
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new RuntimeException("Tenant not found"));
        tenant.setGscAccessToken(crypto.encrypt(String.valueOf(resp.get("access_token"))));
        if (resp.get("refresh_token") != null) {
            tenant.setGscRefreshToken(crypto.encrypt(String.valueOf(resp.get("refresh_token"))));
        }
        if (!notBlank(tenant.getGscRefreshToken())) {
            throw new RuntimeException("Google did not return a refresh token. Please reconnect and approve access.");
        }
        if (resp.get("expires_in") instanceof Number) {
            tenant.setGscTokenExpiry(Instant.now().plusSeconds(((Number) resp.get("expires_in")).longValue()));
        }
        tenant.setGscSyncError(null);
        String[] account = GoogleAccountInfo.fetch(restTemplate, String.valueOf(resp.get("access_token")));
        tenant.setGscEmail(account[0]);
        tenant.setGscName(account[1]);
        GoogleOAuthService.clearDisabled(tenant, "gsc");
        tenant = tenantRepository.save(tenant);
        try {
            List<Map<String, Object>> properties = listProperties(tenant);
            String picked = pickProperty(properties, tenant.getBusinessWebsite());
            if (picked != null) {
                tenant.setGscProperty(picked);
                tenantRepository.save(tenant);
                sync(tenant);
            }
        } catch (Exception e) {
            markError(tenant, e);
        }
        return tenant;
    }

    @Transactional
    public void disconnect(Tenant tenant) {
        tenant.setGscAccessToken(null);
        tenant.setGscRefreshToken(null);
        tenant.setGscTokenExpiry(null);
        tenant.setGscProperty(null);
        tenant.setGscLastSyncAt(null);
        tenant.setGscSyncError(null);
        tenant.setGscCacheJson(null);
        tenant.setGscEmail(null);
        tenant.setGscName(null);
        GoogleOAuthService.markDisabled(tenant, "gsc");
        tenantRepository.save(tenant);
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listProperties(Tenant tenant) {
        Map<String, Object> body = exchange(HttpMethod.GET, API + "/sites", validAccessToken(tenant), null);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        Object entries = body == null ? null : body.get("siteEntry");
        if (entries instanceof List) {
            for (Object item : (List<Object>) entries) {
                if (!(item instanceof Map)) continue;
                Map<String, Object> entry = (Map<String, Object>) item;
                if (entry.get("siteUrl") == null) continue;
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("siteUrl", String.valueOf(entry.get("siteUrl")));
                row.put("permissionLevel", entry.get("permissionLevel") == null
                        ? null : String.valueOf(entry.get("permissionLevel")));
                out.add(row);
            }
        }
        return out;
    }

    @Transactional
    public Map<String, Object> selectProperty(Tenant tenant, String property) {
        boolean allowed = false;
        for (Map<String, Object> row : listProperties(tenant)) {
            if (String.valueOf(row.get("siteUrl")).equals(property)) allowed = true;
        }
        if (!allowed) {
            throw new IllegalArgumentException("That Search Console property is not available for the connected Google account.");
        }
        tenant.setGscProperty(property);
        tenant.setGscCacheJson(null);
        tenant.setGscLastSyncAt(null);
        tenantRepository.save(tenant);
        return sync(tenant);
    }

    @Transactional
    public Map<String, Object> sync(Tenant tenant) {
        if (!connected(tenant)) return view(tenant);
        if (!notBlank(tenant.getGscProperty())) {
            tenant.setGscSyncError("Connected — choose a Search Console property to start syncing.");
            tenantRepository.save(tenant);
            return view(tenant);
        }
        try {
            String token = validAccessToken(tenant);
            String property = tenant.getGscProperty();
            LocalDate end = syncEndDate(LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur")));
            Map<String, Object> cache = new LinkedHashMap<String, Object>();
            cache.put("property", property);
            // Each section loads independently: a failure in one (e.g. sitemaps)
            // must not discard the rest. Old cache values fill failed sections.
            Map<String, Object> old = readCache(tenant);
            List<String> failures = new ArrayList<String>();
            putSection(cache, old, failures, "range28",
                    () -> totals(token, property, end.minusDays(27), end));
            putSection(cache, old, failures, "range90",
                    () -> totals(token, property, end.minusDays(89), end));
            putSection(cache, old, failures, "topQueries",
                    () -> dimensionRows(token, property, end.minusDays(89), end, "query", "query", 20));
            putSection(cache, old, failures, "topPages",
                    () -> dimensionRows(token, property, end.minusDays(89), end, "page", "page", 20));
            putSection(cache, old, failures, "countries",
                    () -> dimensionRows(token, property, end.minusDays(27), end, "country", "country", 10));
            putSection(cache, old, failures, "devices",
                    () -> dimensionRows(token, property, end.minusDays(27), end, "device", "device", 5));
            putSection(cache, old, failures, "sitemaps",
                    () -> sitemaps(token, property));
            putSection(cache, old, failures, "dailySeries",
                    () -> dimensionRows(token, property, end.minusDays(89), end, "date", "date", 90));
            cache.put("indexNote", "Index coverage totals are not available via the Search Console API; "
                    + "sitemap submitted/indexed counts are from the API. See Search Console for full coverage.");
            if (failures.size() == 8) {
                // Nothing loaded: keep the old cache untouched, surface the detail.
                if (failures.get(0).contains("HTTP 401")) {
                    throw new IllegalStateException(RECONNECT_MESSAGE);
                }
                throw new IllegalStateException(failures.get(0));
            }
            tenant.setGscCacheJson(mapper.writeValueAsString(cache));
            tenant.setGscLastSyncAt(Instant.now());
            tenant.setGscSyncError(failures.isEmpty() ? null
                    : "Some Search Console data could not sync (" + failures.get(0)
                    + ") — showing the rest. Try Refresh.");
            tenantRepository.save(tenant);
        } catch (Exception e) {
            markError(tenant, e);
        }
        return view(tenant);
    }

    /** Daily midnight KL (00:02, staggered after Social Insights 00:00). */
    @Scheduled(cron = "0 2 0 * * *", zone = "Asia/Kuala_Lumpur")
    public void dailySync() {
        if (!configured()) return;
        for (Tenant tenant : tenantRepository.findByGscRefreshTokenIsNotNull()) {
            if (!notBlank(tenant.getGscProperty())) continue;
            try {
                sync(tenant);
            } catch (Exception e) {
                log.warn("GSC daily sync failed for tenant {}", tenant.getCode());
            }
        }
    }

    public Map<String, Object> view(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("configured", configured());
        out.put("connected", connected(tenant));
        out.put("searchConsoleConnected", connected(tenant));
        out.put("property", tenant == null ? null : tenant.getGscProperty());
        out.put("siteUrl", tenant == null ? null : tenant.getGscProperty());
        out.put("lastSyncAt", tenant == null || tenant.getGscLastSyncAt() == null
                ? null : tenant.getGscLastSyncAt().toString());
        String error = tenant == null ? null : tenant.getGscSyncError();
        // Legacy rows must never show raw Google JSON / <EOL> markers.
        if (error != null && (error.contains("{") || error.contains("<EOL>"))) {
            error = error.toLowerCase().contains("invalid_grant") ? RECONNECT_MESSAGE : "Search Console sync failed — try Refresh.";
        }
        out.put("syncError", error);
        out.put("needsReconnect", RECONNECT_MESSAGE.equals(error));
        out.put("needsPropertyPick", connected(tenant) && !notBlank(tenant.getGscProperty()));
        if (!configured()) {
            out.put("note", "Google Search Console is not configured on the server yet. "
                    + "Set GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET in the server .env, enable the "
                    + "Google Search Console API, add scope " + SCOPE + " to the OAuth consent screen, "
                    + "and add redirect URI " + redirectUri() + " in Google Cloud Console.");
        }
        Map<String, Object> cache = readCache(tenant);
        if (cache != null) {
            out.putAll(cache);
            out.put("property", tenant.getGscProperty());
            out.put("siteUrl", tenant.getGscProperty());
            out.put("keywords", cache.get("topQueries") == null
                    ? Collections.emptyList() : cache.get("topQueries"));
            if (cache.get("dailySeries") == null) out.put("dailySeries", Collections.emptyList());
        } else {
            out.put("keywords", Collections.emptyList());
            out.put("topQueries", Collections.emptyList());
            out.put("topPages", Collections.emptyList());
            out.put("dailySeries", Collections.emptyList());
        }
        out.put("connected", connected(tenant));
        out.put("searchConsoleConnected", connected(tenant));
        out.put("configured", configured());
        out.put("lastSyncAt", tenant == null || tenant.getGscLastSyncAt() == null
                ? null : tenant.getGscLastSyncAt().toString());
        out.put("syncError", error);
        out.put("needsReconnect", RECONNECT_MESSAGE.equals(error));
        out.put("needsPropertyPick", connected(tenant) && !notBlank(tenant.getGscProperty()));
        out.put("connectedEmail", connected(tenant) ? tenant.getGscEmail() : null);
        out.put("connectedName", connected(tenant) ? tenant.getGscName() : null);
        return out;
    }

    public Map<String, Object> fetchSeoData(Tenant tenant) {
        return view(tenant);
    }

    /** GSC data lags ~2-3 days; never ask for today/yesterday. */
    static LocalDate syncEndDate(LocalDate today) {
        return today.minusDays(3);
    }

    private interface SectionLoader {
        Object load() throws Exception;
    }

    private void putSection(Map<String, Object> cache, Map<String, Object> old,
                            List<String> failures, String key, SectionLoader loader) {
        try {
            cache.put(key, loader.load());
        } catch (Exception e) {
            failures.add(key + ": " + describeError(e));
            if (old != null && old.get(key) != null) cache.put(key, old.get(key));
        }
    }

    /**
     * Human-readable, sanitized error detail for the UI. Includes Google's own
     * error message (never tokens/headers) so failures are diagnosable.
     */
    static String describeError(Exception e) {
        if (e instanceof HttpClientErrorException) {
            HttpClientErrorException http = (HttpClientErrorException) e;
            int status = http.getStatusCode().value();
            String detail = googleErrorMessage(http.getResponseBodyAsString());
            return "HTTP " + status + (detail == null ? "" : ": " + detail);
        }
        String msg = e.getMessage();
        return msg == null || msg.trim().isEmpty() ? e.getClass().getSimpleName() : truncate(msg.trim());
    }

    static String googleErrorMessage(String body) {
        if (body == null || body.trim().isEmpty()) return null;
        try {
            Map<String, Object> parsed = new ObjectMapper().readValue(body,
                    new TypeReference<Map<String, Object>>() { });
            Object error = parsed.get("error");
            if (error instanceof Map) {
                Object message = ((Map<?, ?>) error).get("message");
                if (message != null && !String.valueOf(message).trim().isEmpty()) {
                    return truncate(String.valueOf(message).trim());
                }
            }
            Object message = parsed.get("message");
            if (message != null && !String.valueOf(message).trim().isEmpty()) {
                return truncate(String.valueOf(message).trim());
            }
        } catch (Exception ignored) {
            // Non-JSON body: fall through, do not echo raw bodies to the UI.
        }
        return null;
    }

    private static String truncate(String value) {
        String clean = value.replaceAll("\\s+", " ");
        return clean.length() <= 200 ? clean : clean.substring(0, 200) + "...";
    }

    private Map<String, Object> totals(String token, String property, LocalDate start, LocalDate end) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("startDate", start.toString());
        body.put("endDate", end.toString());
        body.put("type", "web");
        Map<String, Object> resp = exchange(HttpMethod.POST,
                siteUrl(property, "/searchAnalytics/query"), token, body);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("startDate", start.toString());
        out.put("endDate", end.toString());
        List<Map<String, Object>> rows = rows(resp);
        if (rows.isEmpty()) {
            out.put("clicks", 0L);
            out.put("impressions", 0L);
            out.put("ctrPercent", 0.0d);
            out.put("position", null);
        } else {
            Map<String, Object> row = rows.get(0);
            out.put("clicks", roundLong(row.get("clicks")));
            out.put("impressions", roundLong(row.get("impressions")));
            out.put("ctrPercent", ctrPercent(row.get("ctr")));
            out.put("position", round2(row.get("position")));
        }
        return out;
    }

    private List<Map<String, Object>> dimensionRows(String token, String property, LocalDate start,
                                                    LocalDate end, String dimension, String keyName, int limit) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("startDate", start.toString());
        body.put("endDate", end.toString());
        body.put("type", "web");
        body.put("dimensions", Collections.singletonList(dimension));
        body.put("rowLimit", limit);
        Map<String, Object> resp = exchange(HttpMethod.POST,
                siteUrl(property, "/searchAnalytics/query"), token, body);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows(resp)) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            Object keys = row.get("keys");
            String key = "";
            if (keys instanceof List && !((List<?>) keys).isEmpty()) {
                key = String.valueOf(((List<?>) keys).get(0));
            }
            item.put(keyName, key);
            item.put("clicks", roundLong(row.get("clicks")));
            item.put("impressions", roundLong(row.get("impressions")));
            item.put("ctrPercent", ctrPercent(row.get("ctr")));
            item.put("position", round2(row.get("position")));
            out.add(item);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> sitemaps(String token, String property) {
        Map<String, Object> resp = exchange(HttpMethod.GET,
                siteUrl(property, "/sitemaps"), token, null);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        Object list = resp == null ? null : resp.get("sitemap");
        if (list instanceof List) {
            for (Object item : (List<Object>) list) {
                if (!(item instanceof Map)) continue;
                Map<String, Object> sm = (Map<String, Object>) item;
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("path", sm.get("path") == null ? null : String.valueOf(sm.get("path")));
                row.put("lastDownloaded", sm.get("lastDownloaded") == null ? null : String.valueOf(sm.get("lastDownloaded")));
                row.put("isPending", Boolean.TRUE.equals(sm.get("isPending")));
                row.put("errors", roundLong(sm.get("errors")));
                row.put("warnings", roundLong(sm.get("warnings")));
                long submitted = 0L;
                long indexed = 0L;
                Object contents = sm.get("contents");
                if (contents instanceof List) {
                    for (Object c : (List<Object>) contents) {
                        if (!(c instanceof Map)) continue;
                        Map<String, Object> content = (Map<String, Object>) c;
                        submitted += roundLong(content.get("submitted"));
                        indexed += roundLong(content.get("indexed"));
                    }
                }
                row.put("submitted", submitted);
                row.put("indexed", indexed);
                out.add(row);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> resp) {
        Object rows = resp == null ? null : resp.get("rows");
        if (rows instanceof List) return (List<Map<String, Object>>) rows;
        return Collections.emptyList();
    }

    private String validAccessToken(Tenant tenant) {
        if (!connected(tenant)) {
            throw new IllegalStateException(RECONNECT_MESSAGE);
        }
        if (tenant.getGscTokenExpiry() != null
                && Instant.now().isAfter(tenant.getGscTokenExpiry().minusSeconds(60))) {
            MultiValueMap<String, String> params = new LinkedMultiValueMap<String, String>();
            params.add("client_id", googleProperties.getClientId());
            params.add("client_secret", googleProperties.getClientSecret());
            params.add("refresh_token", crypto.decrypt(tenant.getGscRefreshToken()));
            params.add("grant_type", "refresh_token");
            Map<String, Object> resp;
            try {
                resp = postForm(TOKEN_URL, params);
            } catch (HttpClientErrorException e) {
                throw new IllegalStateException(RECONNECT_MESSAGE);
            }
            if (resp == null || resp.get("access_token") == null) {
                throw new IllegalStateException(RECONNECT_MESSAGE);
            }
            tenant.setGscAccessToken(crypto.encrypt(String.valueOf(resp.get("access_token"))));
            if (resp.get("expires_in") instanceof Number) {
                tenant.setGscTokenExpiry(Instant.now().plusSeconds(((Number) resp.get("expires_in")).longValue()));
            }
            tenantRepository.save(tenant);
        }
        return crypto.decrypt(tenant.getGscAccessToken());
    }

    static boolean isInvalidGrant(HttpClientErrorException e) {
        try {
            String body = e.getResponseBodyAsString();
            return body != null && body.toLowerCase().contains("invalid_grant");
        } catch (Exception ignored) {
            return false;
        }
    }

    private void markError(Tenant tenant, Exception e) {
        String message;
        if (RECONNECT_MESSAGE.equals(e.getMessage())) {
            message = RECONNECT_MESSAGE;
        } else if (e instanceof HttpClientErrorException
                && (((HttpClientErrorException) e).getStatusCode().value() == 401
                    || isInvalidGrant((HttpClientErrorException) e))) {
            message = RECONNECT_MESSAGE;
        } else {
            message = "Search Console sync failed (" + describeError(e) + ") — try Refresh.";
        }
        log.warn("GSC sync error for tenant {}: {}", tenant.getCode(), message);
        tenant.setGscSyncError(message);
        tenantRepository.save(tenant);
    }

    private Map<String, Object> readCache(Tenant tenant) {
        if (tenant == null || !notBlank(tenant.getGscCacheJson())) return null;
        try {
            return mapper.readValue(tenant.getGscCacheJson(),
                    new TypeReference<Map<String, Object>>() { });
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> postForm(String url, MultiValueMap<String, String> params) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        return restTemplate.postForObject(url, new HttpEntity<MultiValueMap<String, String>>(params, headers), Map.class);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> exchange(HttpMethod method, String url, String token, Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        // Pass a URI, not a String: RestTemplate re-encodes String URLs as URI
        // templates, turning the already-encoded siteUrl (%2F) into %252F,
        // which Google rejects with HTTP 400. A URI is sent as-is.
        return restTemplate.exchange(URI.create(url), method,
                new HttpEntity<Map<String, Object>>(body, headers), Map.class).getBody();
    }

    /** Fully-encoded Search Console API URL for a property (single encoding). */
    static String siteUrl(String property, String suffix) {
        return API + "/sites/" + enc(property) + suffix;
    }

    private String redirectUri() {
        return appProperties.getPublicBaseUrl() + "/api/oauth/google/callback";
    }

    static String pickProperty(List<Map<String, Object>> properties, String businessWebsite) {
        if (properties == null || properties.isEmpty()) return null;
        String host = hostOf(businessWebsite);
        if (host != null) {
            for (Map<String, Object> row : properties) {
                String siteUrl = String.valueOf(row.get("siteUrl"));
                if (host.equals(hostOf(siteUrl))) return siteUrl;
            }
        }
        if (properties.size() == 1) return String.valueOf(properties.get(0).get("siteUrl"));
        return null;
    }

    static String hostOf(String value) {
        if (!notBlank(value)) return null;
        String v = value.trim().toLowerCase();
        if (v.startsWith("sc-domain:")) v = v.substring("sc-domain:".length());
        v = v.replaceFirst("^https?://", "");
        int slash = v.indexOf('/');
        if (slash >= 0) v = v.substring(0, slash);
        int colon = v.indexOf(':');
        if (colon >= 0) v = v.substring(0, colon);
        if (v.startsWith("www.")) v = v.substring(4);
        return v.isEmpty() ? null : v;
    }

    private static long roundLong(Object value) {
        return value instanceof Number ? Math.round(((Number) value).doubleValue()) : 0L;
    }

    private static Double round2(Object value) {
        if (!(value instanceof Number)) return null;
        return Math.round(((Number) value).doubleValue() * 100.0d) / 100.0d;
    }

    private static double ctrPercent(Object value) {
        if (!(value instanceof Number)) return 0.0d;
        return Math.round(((Number) value).doubleValue() * 10000.0d) / 100.0d;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception e) {
            return value;
        }
    }
}
