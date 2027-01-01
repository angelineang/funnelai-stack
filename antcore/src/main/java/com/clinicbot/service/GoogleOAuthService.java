package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.GoogleProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Unified Google connection (Angeline 2026-12-31: "why need connect google
 * acc in so many place, can just use one login?").
 *
 * One OAuth consent (feature checkboxes in the Dashboard Google card) requests
 * the selected feature scopes + identity in a single login. The granted
 * token is stored AES-256-GCM encrypted as the unified connection AND
 * written into each selected feature's existing token fields, so Calendar /
 * Search Console / Business Profile keep working unchanged and one
 * reconnect refreshes every selected feature. Features not selected keep
 * their legacy per-feature token (fallback) until the owner connects them
 * through the hub. Per-feature disable clears only that feature locally;
 * revoking access on Google's side disconnects everything at once.
 * Tokens are never logged or returned.
 */
@Service
public class GoogleOAuthService {

    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";

    public static final String STATE_PREFIX = "google:";
    public static final String FEATURE_CALENDAR = "calendar";
    public static final String FEATURE_GSC = "gsc";
    public static final String FEATURE_GBP = "gbp";
    public static final List<String> ALL_FEATURES =
            Arrays.asList(FEATURE_CALENDAR, FEATURE_GSC, FEATURE_GBP);

    static final String CALENDAR_SCOPES =
            "https://www.googleapis.com/auth/calendar.events https://www.googleapis.com/auth/calendar.freebusy";
    static final String GSC_SCOPE = "https://www.googleapis.com/auth/webmasters.readonly";
    static final String GBP_SCOPE = "https://www.googleapis.com/auth/business.manage";
    static final String TESTING_NOTE =
            "While Google verification is pending (Testing mode), Google expires "
                    + "connections after about 7 days. One reconnect here restores every selected feature.";

    private final GoogleProperties googleProperties;
    private final AppProperties appProperties;
    private final TenantRepository tenantRepository;
    private final ModelKeyCrypto crypto;
    private final RestTemplate restTemplate;

    public GoogleOAuthService(GoogleProperties googleProperties,
                               AppProperties appProperties,
                               TenantRepository tenantRepository,
                               ModelKeyCrypto crypto,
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

    /** Normalise a feature csv/list; empty or unknown-only falls back to all features. */
    public static List<String> parseFeatures(String csv) {
        Set<String> out = new LinkedHashSet<String>();
        if (csv != null) {
            for (String part : csv.split(",")) {
                String f = part.trim().toLowerCase();
                if (ALL_FEATURES.contains(f)) out.add(f);
            }
        }
        return out.isEmpty() ? new ArrayList<String>(ALL_FEATURES) : new ArrayList<String>(out);
    }

    static String scopesFor(List<String> features) {
        List<String> scopes = new ArrayList<String>();
        if (features.contains(FEATURE_CALENDAR)) scopes.add(CALENDAR_SCOPES);
        if (features.contains(FEATURE_GSC)) scopes.add(GSC_SCOPE);
        if (features.contains(FEATURE_GBP)) scopes.add(GBP_SCOPE);
        scopes.add(GoogleAccountInfo.IDENTITY_SCOPES);
        return String.join(" ", scopes);
    }

    public String buildUnifiedAuthUrl(Tenant tenant, List<String> features) {
        if (!configured()) return null;
        List<String> selected = parseFeatures(String.join(",", features));
        try {
            return AUTH_URL
                    + "?client_id=" + encode(googleProperties.getClientId())
                    + "&redirect_uri=" + encode(redirectUri())
                    + "&response_type=code"
                    + "&scope=" + encode(scopesFor(selected))
                    + "&access_type=offline"
                    + "&prompt=consent"
                    + "&state=" + encode(STATE_PREFIX + tenant.getId() + ":" + String.join(",", selected));
        } catch (UnsupportedEncodingException e) {
            throw new RuntimeException("Failed to build Google auth URL", e);
        }
    }

    /** Legacy entry point: now one unified login for all features. */
    public String buildAuthUrl(Long tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new RuntimeException("Tenant not found: " + tenantId));
        return buildUnifiedAuthUrl(tenant, ALL_FEATURES);
    }

    @SuppressWarnings("unchecked")
    @Transactional
    public Tenant handleUnifiedCallback(String code, Long tenantId, List<String> features) {
        List<String> selected = parseFeatures(String.join(",", features));
        Map<String, Object> resp = exchangeCode(code);
        String accessToken = String.valueOf(resp.get("access_token"));
        Object refresh = resp.get("refresh_token");
        if (refresh == null || String.valueOf(refresh).trim().isEmpty()) {
            throw new RuntimeException(
                    "Google did not return a refresh token. Please reconnect and approve access.");
        }
        String refreshToken = String.valueOf(refresh);
        Instant expiry = resp.get("expires_in") instanceof Number
                ? Instant.now().plusSeconds(((Number) resp.get("expires_in")).longValue()) : null;
        String grantedScopes = resp.get("scope") == null
                ? scopesFor(selected) : String.valueOf(resp.get("scope"));

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new RuntimeException("Tenant not found: " + tenantId));
        String[] account = GoogleAccountInfo.fetch(restTemplate, accessToken);

        // Unified connection (encrypted; legacy plaintext rows are replaced).
        tenant.setGoogleAccessToken(crypto.encrypt(accessToken));
        tenant.setGoogleRefreshToken(crypto.encrypt(refreshToken));
        tenant.setGoogleTokenExpiry(expiry);
        tenant.setGoogleEmail(account[0]);
        tenant.setGoogleName(account[1]);
        tenant.setGoogleScopes(grantedScopes);

        // Same grant into each selected feature so existing sync code works
        // unchanged; unselected features keep their legacy token (fallback).
        if (selected.contains(FEATURE_CALENDAR)) {
            tenant.setGcalAccessToken(crypto.encrypt(accessToken));
            tenant.setGcalRefreshToken(crypto.encrypt(refreshToken));
            tenant.setGcalTokenExpiry(expiry);
            if (!notBlank(tenant.getGcalCalendarId())) tenant.setGcalCalendarId("primary");
            tenant.setGcalEmail(account[0]);
            tenant.setGcalName(account[1]);
            tenant.setGcalSyncError(null);
        }
        if (selected.contains(FEATURE_GSC)) {
            tenant.setGscAccessToken(crypto.encrypt(accessToken));
            tenant.setGscRefreshToken(crypto.encrypt(refreshToken));
            tenant.setGscTokenExpiry(expiry);
            tenant.setGscEmail(account[0]);
            tenant.setGscName(account[1]);
            tenant.setGscSyncError(null);
        }
        if (selected.contains(FEATURE_GBP)) {
            tenant.setGbpAccessToken(crypto.encrypt(accessToken));
            tenant.setGbpRefreshToken(crypto.encrypt(refreshToken));
            tenant.setGbpTokenExpiry(expiry);
            tenant.setGbpEmail(account[0]);
            tenant.setGbpName(account[1]);
            tenant.setGbpSyncError(null);
        }
        tenant.setGoogleDisabledFeatures(removeDisabled(tenant.getGoogleDisabledFeatures(), selected));
        return tenantRepository.save(tenant);
    }

    /** Legacy numeric-state callback: treat as unified connect for all features. */
    public Tenant handleCallback(String code, Long tenantId) {
        return handleUnifiedCallback(code, tenantId, ALL_FEATURES);
    }

    /** Hub status: one account, honest per-feature state, never raw errors. */
    public Map<String, Object> status(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        boolean unified = tenant != null && notBlank(tenant.getGoogleRefreshToken())
                && notBlank(tenant.getGoogleScopes());
        Map<String, Object> features = new LinkedHashMap<String, Object>();
        boolean anyConnected = unified;
        boolean anyNeedsReconnect = false;
        Instant lastSyncedAt = null;
        String email = unified ? tenant.getGoogleEmail() : null;
        String name = unified ? tenant.getGoogleName() : null;
        for (String feature : ALL_FEATURES) {
            Map<String, Object> f = featureStatus(tenant, feature, unified);
            features.put(feature, f);
            if (Boolean.TRUE.equals(f.get("connected"))) {
                anyConnected = true;
                Object featureSynced = f.get("lastSyncedAt");
                if (featureSynced != null) {
                    Instant parsed = Instant.parse(String.valueOf(featureSynced));
                    if (lastSyncedAt == null || parsed.isAfter(lastSyncedAt)) lastSyncedAt = parsed;
                }
            }
            if (Boolean.TRUE.equals(f.get("needsReconnect"))) anyNeedsReconnect = true;
            if (email == null && f.get("connectedEmail") != null) {
                email = String.valueOf(f.get("connectedEmail"));
                name = f.get("connectedName") == null ? null : String.valueOf(f.get("connectedName"));
            }
        }
        out.put("configured", configured());
        out.put("connected", anyConnected);
        out.put("unified", unified);
        out.put("connectedEmail", anyConnected ? email : null);
        out.put("connectedName", anyConnected ? name : null);
        out.put("needsReconnect", anyNeedsReconnect);
        // Latest real per-feature sync (Calendar/GSC/GBP stamps); null = never synced.
        out.put("lastSyncedAt", lastSyncedAt == null ? null : lastSyncedAt.toString());
        out.put("features", features);
        out.put("testingNote", TESTING_NOTE);
        return out;
    }

    private Map<String, Object> featureStatus(Tenant tenant, String feature, boolean unified) {
        Map<String, Object> f = new LinkedHashMap<String, Object>();
        boolean disabled = isDisabled(tenant, feature);
        String refresh = featureRefreshToken(tenant, feature);
        boolean connected = !disabled && notBlank(refresh);
        boolean scopeGranted = unified && scopeGranted(tenant.getGoogleScopes(), feature);
        f.put("connected", connected);
        f.put("disabled", disabled);
        f.put("scopeGranted", scopeGranted || (connected && !unified));
        f.put("source", !connected ? "none" : (scopeGranted ? "unified" : "legacy"));
        f.put("connectedEmail", connected ? featureEmail(tenant, feature) : null);
        f.put("connectedName", connected ? featureName(tenant, feature) : null);
        f.put("needsReconnect", connected && isReconnectError(featureSyncError(tenant, feature)));
        Instant synced = featureLastSyncAt(tenant, feature);
        f.put("lastSyncedAt", connected && synced != null ? synced.toString() : null);
        return f;
    }

    static boolean scopeGranted(String grantedScopes, String feature) {
        if (grantedScopes == null) return false;
        if (FEATURE_CALENDAR.equals(feature)) {
            return grantedScopes.contains("calendar.events") || grantedScopes.contains("auth/calendar");
        }
        if (FEATURE_GSC.equals(feature)) return grantedScopes.contains("webmasters.readonly");
        if (FEATURE_GBP.equals(feature)) return grantedScopes.contains("business.manage");
        return false;
    }

    static boolean isReconnectError(String stored) {
        if (stored == null) return false;
        String lower = stored.toLowerCase();
        return lower.contains("invalid_grant")
                || lower.contains("token has been expired or revoked")
                || lower.contains("connection expired");
    }

    /** Disconnect everything Google for this tenant (unified + all features). */
    @Transactional
    public void disconnectAll(Tenant tenant) {
        tenant.setGoogleAccessToken(null);
        tenant.setGoogleRefreshToken(null);
        tenant.setGoogleTokenExpiry(null);
        tenant.setGoogleEmail(null);
        tenant.setGoogleName(null);
        tenant.setGoogleScopes(null);
        tenant.setGoogleDisabledFeatures(null);
        clearFeature(tenant, FEATURE_CALENDAR);
        clearFeature(tenant, FEATURE_GSC);
        clearFeature(tenant, FEATURE_GBP);
        tenantRepository.save(tenant);
    }

    /**
     * Disable one feature locally. Note: the Google grant itself is shared,
     * so revoking access in the Google account disconnects all features.
     */
    @Transactional
    public void disableFeature(Tenant tenant, String feature) {
        if (!ALL_FEATURES.contains(feature)) {
            throw new IllegalArgumentException("Unknown Google feature: " + feature);
        }
        clearFeature(tenant, feature);
        Set<String> disabled = new LinkedHashSet<String>();
        if (notBlank(tenant.getGoogleDisabledFeatures())) {
            disabled.addAll(Arrays.asList(tenant.getGoogleDisabledFeatures().split(",")));
        }
        disabled.add(feature);
        tenant.setGoogleDisabledFeatures(String.join(",", disabled));
        tenantRepository.save(tenant);
    }

    private void clearFeature(Tenant tenant, String feature) {
        if (FEATURE_CALENDAR.equals(feature)) {
            tenant.setGcalAccessToken(null); tenant.setGcalRefreshToken(null);
            tenant.setGcalTokenExpiry(null); tenant.setGcalSyncError(null);
            tenant.setGcalEmail(null); tenant.setGcalName(null);
        } else if (FEATURE_GSC.equals(feature)) {
            tenant.setGscAccessToken(null); tenant.setGscRefreshToken(null);
            tenant.setGscTokenExpiry(null); tenant.setGscSyncError(null);
            tenant.setGscEmail(null); tenant.setGscName(null);
        } else if (FEATURE_GBP.equals(feature)) {
            tenant.setGbpAccessToken(null); tenant.setGbpRefreshToken(null);
            tenant.setGbpTokenExpiry(null); tenant.setGbpSyncError(null);
            tenant.setGbpEmail(null); tenant.setGbpName(null);
        }
    }

    private static boolean isDisabled(Tenant tenant, String feature) {
        return tenant != null && notBlank(tenant.getGoogleDisabledFeatures())
                && Arrays.asList(tenant.getGoogleDisabledFeatures().split(",")).contains(feature);
    }

    private static String removeDisabled(String current, List<String> selected) {
        if (!notBlank(current)) return null;
        List<String> keep = new ArrayList<String>();
        for (String f : current.split(",")) {
            if (!selected.contains(f.trim())) keep.add(f.trim());
        }
        return keep.isEmpty() ? null : String.join(",", keep);
    }

    private static String featureRefreshToken(Tenant t, String feature) {
        if (t == null) return null;
        if (FEATURE_CALENDAR.equals(feature)) return t.getGcalRefreshToken();
        if (FEATURE_GSC.equals(feature)) return t.getGscRefreshToken();
        return t.getGbpRefreshToken();
    }

    private static String featureEmail(Tenant t, String feature) {
        if (FEATURE_CALENDAR.equals(feature)) return t.getGcalEmail();
        if (FEATURE_GSC.equals(feature)) return t.getGscEmail();
        return t.getGbpEmail();
    }

    private static String featureName(Tenant t, String feature) {
        if (FEATURE_CALENDAR.equals(feature)) return t.getGcalName();
        if (FEATURE_GSC.equals(feature)) return t.getGscName();
        return t.getGbpName();
    }

    private static Instant featureLastSyncAt(Tenant t, String feature) {
        if (t == null) return null;
        if (FEATURE_CALENDAR.equals(feature)) return t.getGcalLastSyncAt();
        if (FEATURE_GSC.equals(feature)) return t.getGscLastSyncAt();
        return t.getGbpLastSyncAt();
    }

    private static String featureSyncError(Tenant t, String feature) {
        if (FEATURE_CALENDAR.equals(feature)) return t.getGcalSyncError();
        if (FEATURE_GSC.equals(feature)) return t.getGscSyncError();
        return t.getGbpSyncError();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> exchangeCode(String code) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        MultiValueMap<String, String> params = new LinkedMultiValueMap<String, String>();
        params.add("code", code);
        params.add("client_id", googleProperties.getClientId());
        params.add("client_secret", googleProperties.getClientSecret());
        params.add("redirect_uri", redirectUri());
        params.add("grant_type", "authorization_code");
        Map<String, Object> resp;
        try {
            resp = restTemplate.postForObject(TOKEN_URL, new HttpEntity<MultiValueMap<String, String>>(params, headers), Map.class);
        } catch (HttpStatusCodeException e) {
            throw new RuntimeException("Google connect failed — please try connecting again.");
        }
        if (resp == null || resp.get("access_token") == null) {
            throw new RuntimeException("Google connect failed — please try connecting again.");
        }
        return resp;
    }

    @SuppressWarnings("unchecked")
    public String refreshAccessToken(Tenant tenant) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        MultiValueMap<String, String> params = new LinkedMultiValueMap<String, String>();
        params.add("client_id", googleProperties.getClientId());
        params.add("client_secret", googleProperties.getClientSecret());
        // decrypt() returns legacy plaintext as-is, so old rows still refresh.
        params.add("refresh_token", crypto.decrypt(tenant.getGoogleRefreshToken()));
        params.add("grant_type", "refresh_token");
        Map<String, Object> response;
        try {
            response = restTemplate.postForObject(TOKEN_URL,
                    new HttpEntity<MultiValueMap<String, String>>(params, headers), Map.class);
        } catch (HttpStatusCodeException e) {
            throw new RuntimeException("Google connection expired — reconnect Google to resume sync.");
        }
        if (response == null || response.get("access_token") == null) {
            throw new RuntimeException("Google connection expired — reconnect Google to resume sync.");
        }
        String accessToken = String.valueOf(response.get("access_token"));
        tenant.setGoogleAccessToken(crypto.encrypt(accessToken));
        if (response.get("expires_in") instanceof Number) {
            tenant.setGoogleTokenExpiry(Instant.now().plusSeconds(((Number) response.get("expires_in")).longValue()));
        }
        tenantRepository.save(tenant);
        return accessToken;
    }

    public String getValidAccessToken(Tenant tenant) {
        if (!tenant.isGoogleConnected()) {
            throw new RuntimeException("Google not connected for tenant: " + tenant.getCode());
        }
        if (tenant.getGoogleTokenExpiry() != null
                && Instant.now().isAfter(tenant.getGoogleTokenExpiry().minusSeconds(60))) {
            return refreshAccessToken(tenant);
        }
        return crypto.decrypt(tenant.getGoogleAccessToken());
    }

    private String redirectUri() {
        return appProperties.getPublicBaseUrl() + "/api/oauth/google/callback";
    }

    private static boolean notBlank(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private static String encode(String value) throws UnsupportedEncodingException {
        return URLEncoder.encode(value, "UTF-8");
    }
}
