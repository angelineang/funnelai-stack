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
 * Split Google connections (Stage 1): two separate Dashboard cards/groups.
 *
 * GROUP_CALENDAR ("calendar") requests only Calendar scopes and stores its
 * grant in the existing gcal token columns. GROUP_BUSINESS ("business",
 * shown as "Google Business + SEO") requests only webmasters.readonly +
 * business.manage and stores its grant in the existing gsc/gbp token columns.
 * Those columns already exist and are nullable, so old databases need no
 * new DDL. Connect / reconnect / disconnect / expiry of one group never
 * clears the other group's tokens.
 *
 * Existing unified connections are preserved with no forced reconnect: the
 * old unified grant (google token columns) is copied into each enabled
 * feature's columns that is still empty (see migrateUnified), so both
 * groups keep working until each is reconnected on its own. A group the
 * owner disconnects is marked disabled so the old unified grant is never
 * silently copied back. Tokens are never logged or returned.
 */
@Service
public class GoogleOAuthService {

    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";

    public static final String STATE_PREFIX = "google:";
    public static final String GROUP_STATE_PREFIX = "google-group:";
    public static final String GROUP_CALENDAR = "calendar";
    public static final String GROUP_BUSINESS = "business";
    public static final List<String> ALL_GROUPS =
            Arrays.asList(GROUP_CALENDAR, GROUP_BUSINESS);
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
                    + "connections after about 7 days. Reconnecting one card only "
                    + "restores that card; the other Google card is not affected.";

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

    /** Normalise a group name; null when unknown (caller must reject). */
    public static String parseGroup(String group) {
        if (group == null) return null;
        String g = group.trim().toLowerCase();
        if (GROUP_CALENDAR.equals(g)) return GROUP_CALENDAR;
        if (GROUP_BUSINESS.equals(g) || "business-seo".equals(g)
                || "business_seo".equals(g) || "seo".equals(g)) return GROUP_BUSINESS;
        return null;
    }

    public static List<String> featuresForGroup(String group) {
        if (GROUP_CALENDAR.equals(group)) return Arrays.asList(FEATURE_CALENDAR);
        if (GROUP_BUSINESS.equals(group)) return Arrays.asList(FEATURE_GSC, FEATURE_GBP);
        throw new IllegalArgumentException("Unknown Google group: " + group);
    }

    /** Group for a legacy feature list, or null when it spans both groups. */
    public static String groupForFeatures(List<String> features) {
        boolean calendar = features.contains(FEATURE_CALENDAR);
        boolean business = features.contains(FEATURE_GSC) || features.contains(FEATURE_GBP);
        if (calendar && !business) return GROUP_CALENDAR;
        if (business && !calendar) return GROUP_BUSINESS;
        return null;
    }

    static String scopesForGroup(String group) {
        return scopesFor(featuresForGroup(group));
    }

    static String scopesFor(List<String> features) {
        List<String> scopes = new ArrayList<String>();
        if (features.contains(FEATURE_CALENDAR)) scopes.add(CALENDAR_SCOPES);
        if (features.contains(FEATURE_GSC)) scopes.add(GSC_SCOPE);
        if (features.contains(FEATURE_GBP)) scopes.add(GBP_SCOPE);
        scopes.add(GoogleAccountInfo.IDENTITY_SCOPES);
        return String.join(" ", scopes);
    }

    public String buildGroupAuthUrl(Tenant tenant, String group) {
        String parsed = parseGroup(group);
        if (parsed == null) throw new IllegalArgumentException("Unknown Google group: " + group);
        if (!configured()) return null;
        try {
            return AUTH_URL
                    + "?client_id=" + encode(googleProperties.getClientId())
                    + "&redirect_uri=" + encode(redirectUri())
                    + "&response_type=code"
                    + "&scope=" + encode(scopesForGroup(parsed))
                    + "&access_type=offline"
                    + "&prompt=consent"
                    + "&state=" + encode(GROUP_STATE_PREFIX + tenant.getId() + ":" + parsed);
        } catch (UnsupportedEncodingException e) {
            throw new RuntimeException("Failed to build Google auth URL", e);
        }
    }

    /** Legacy entry point: only a single-group feature list is allowed now. */
    public String buildUnifiedAuthUrl(Tenant tenant, List<String> features) {
        String group = groupForFeatures(features);
        if (group == null) {
            throw new IllegalArgumentException(
                    "Google Calendar and Google Business + SEO connect separately.");
        }
        return buildGroupAuthUrl(tenant, group);
    }

    /** Legacy entry point: Calendar group only (its only historical caller). */
    public String buildAuthUrl(Long tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new RuntimeException("Tenant not found: " + tenantId));
        return buildGroupAuthUrl(tenant, GROUP_CALENDAR);
    }

    @Transactional
    public Tenant handleGroupCallback(String code, Long tenantId, String group) {
        String parsed = parseGroup(group);
        if (parsed == null) throw new IllegalArgumentException("Unknown Google group: " + group);
        return applyGrant(code, tenantId, featuresForGroup(parsed), false);
    }

    /**
     * Legacy unified-state callback (consent started before the split):
     * the grant the owner already approved is stored as before so neither
     * group needs a forced reconnect. New connects use group state only.
     */
    @Transactional
    public Tenant handleUnifiedCallback(String code, Long tenantId, List<String> features) {
        return applyGrant(code, tenantId, features, true);
    }

    @SuppressWarnings("unchecked")
    private Tenant applyGrant(String code, Long tenantId, List<String> features,
                              boolean storeUnified) {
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

        if (storeUnified) {
            // Legacy unified connection (encrypted; plaintext rows replaced).
            tenant.setGoogleAccessToken(crypto.encrypt(accessToken));
            tenant.setGoogleRefreshToken(crypto.encrypt(refreshToken));
            tenant.setGoogleTokenExpiry(expiry);
            tenant.setGoogleEmail(account[0]);
            tenant.setGoogleName(account[1]);
            tenant.setGoogleScopes(grantedScopes);
        }
        // Preserve the other group first: if it still relies on the old
        // unified grant, copy that grant into its columns before this
        // group's new grant lands, so it is never wiped or forced to
        // reconnect by this connect.
        migrateUnified(tenant);

        // Grant into this group's feature columns only; the other group's
        // columns are untouched.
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

    /** Legacy numeric-state callback: consent predates the split; keep it working for both groups. */
    public Tenant handleCallback(String code, Long tenantId) {
        return handleUnifiedCallback(code, tenantId, ALL_FEATURES);
    }

    /**
     * Copy an existing unified grant into each enabled feature column that
     * is still empty, so a pre-split connection keeps both groups working
     * with no forced reconnect. Disabled features are never re-filled.
     * Returns true when something changed (caller persists).
     */
    boolean migrateUnified(Tenant tenant) {
        if (tenant == null || !notBlank(tenant.getGoogleRefreshToken())
                || !notBlank(tenant.getGoogleScopes())) return false;
        boolean changed = false;
        for (String feature : ALL_FEATURES) {
            if (isDisabled(tenant, feature)) continue;
            if (!scopeGranted(tenant.getGoogleScopes(), feature)) continue;
            if (notBlank(featureRefreshToken(tenant, feature))) continue;
            // Copy stored values as-is (encrypted stays encrypted; legacy
            // plaintext still decrypts as plaintext downstream).
            if (FEATURE_CALENDAR.equals(feature)) {
                tenant.setGcalAccessToken(tenant.getGoogleAccessToken());
                tenant.setGcalRefreshToken(tenant.getGoogleRefreshToken());
                tenant.setGcalTokenExpiry(tenant.getGoogleTokenExpiry());
                if (!notBlank(tenant.getGcalCalendarId())) tenant.setGcalCalendarId("primary");
                tenant.setGcalEmail(tenant.getGoogleEmail());
                tenant.setGcalName(tenant.getGoogleName());
            } else if (FEATURE_GSC.equals(feature)) {
                tenant.setGscAccessToken(tenant.getGoogleAccessToken());
                tenant.setGscRefreshToken(tenant.getGoogleRefreshToken());
                tenant.setGscTokenExpiry(tenant.getGoogleTokenExpiry());
                tenant.setGscEmail(tenant.getGoogleEmail());
                tenant.setGscName(tenant.getGoogleName());
            } else {
                tenant.setGbpAccessToken(tenant.getGoogleAccessToken());
                tenant.setGbpRefreshToken(tenant.getGoogleRefreshToken());
                tenant.setGbpTokenExpiry(tenant.getGoogleTokenExpiry());
                tenant.setGbpEmail(tenant.getGoogleEmail());
                tenant.setGbpName(tenant.getGoogleName());
            }
            changed = true;
        }
        return changed;
    }

    /** Split status: per-group + per-feature state, never raw errors. */
    public Map<String, Object> status(Tenant tenant) {
        if (tenant != null && migrateUnified(tenant) && tenant.getId() != null) {
            tenantRepository.save(tenant);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        boolean unified = tenant != null && notBlank(tenant.getGoogleRefreshToken())
                && notBlank(tenant.getGoogleScopes());
        Map<String, Object> features = new LinkedHashMap<String, Object>();
        boolean anyConnected = false;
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
        Map<String, Object> groups = new LinkedHashMap<String, Object>();
        for (String group : ALL_GROUPS) groups.put(group, groupStatus(group, features));
        out.put("groups", groups);
        out.put("testingNote", TESTING_NOTE);
        return out;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> groupStatus(String group, Map<String, Object> features) {
        Map<String, Object> g = new LinkedHashMap<String, Object>();
        boolean connected = false;
        boolean needsReconnect = false;
        Instant lastSyncedAt = null;
        String email = null;
        String name = null;
        Map<String, Object> groupFeatures = new LinkedHashMap<String, Object>();
        for (String feature : featuresForGroup(group)) {
            Map<String, Object> f = (Map<String, Object>) features.get(feature);
            groupFeatures.put(feature, f);
            if (Boolean.TRUE.equals(f.get("connected"))) {
                connected = true;
                if (email == null && f.get("connectedEmail") != null) {
                    email = String.valueOf(f.get("connectedEmail"));
                    name = f.get("connectedName") == null ? null
                            : String.valueOf(f.get("connectedName"));
                }
                if (f.get("lastSyncedAt") != null) {
                    Instant parsed = Instant.parse(String.valueOf(f.get("lastSyncedAt")));
                    if (lastSyncedAt == null || parsed.isAfter(lastSyncedAt)) lastSyncedAt = parsed;
                }
            }
            if (Boolean.TRUE.equals(f.get("needsReconnect"))) needsReconnect = true;
        }
        g.put("group", group);
        g.put("connected", connected);
        g.put("needsReconnect", needsReconnect);
        g.put("connectedEmail", connected ? email : null);
        g.put("connectedName", connected ? name : null);
        g.put("lastSyncedAt", lastSyncedAt == null ? null : lastSyncedAt.toString());
        boolean anyFailed = false;
        boolean anyOk = false;
        for (String feature : featuresForGroup(group)) {
            Object state = ((Map<String, Object>) features.get(feature)).get("syncState");
            if ("failed".equals(state)) anyFailed = true;
            if ("ok".equals(state)) anyOk = true;
        }
        g.put("syncState", !connected ? "never" : anyFailed ? "failed" : anyOk ? "ok" : "never");
        g.put("features", groupFeatures);
        return g;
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
        String syncError = featureSyncError(tenant, feature);
        f.put("needsReconnect", connected && isReconnectError(syncError));
        Instant synced = featureLastSyncAt(tenant, feature);
        f.put("lastSyncedAt", connected && synced != null ? synced.toString() : null);
        // Persisted outcome (never the raw error): failed survives reload.
        f.put("syncState", !connected ? "never"
                : syncError != null && !syncError.trim().isEmpty() ? "failed"
                : synced == null ? "never" : "ok");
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

    /**
     * Disconnect one group only. The other group's tokens, account and
     * last-sync are untouched; the old unified grant is kept while the
     * other group may still rely on it, and this group is marked disabled
     * so that grant is never copied back into it.
     */
    @Transactional
    public void disconnectGroup(Tenant tenant, String group) {
        String parsed = parseGroup(group);
        if (parsed == null) throw new IllegalArgumentException("Unknown Google group: " + group);
        migrateUnified(tenant);
        List<String> groupFeatures = featuresForGroup(parsed);
        for (String feature : groupFeatures) clearFeature(tenant, feature);
        Set<String> disabled = new LinkedHashSet<String>();
        if (notBlank(tenant.getGoogleDisabledFeatures())) {
            for (String f : tenant.getGoogleDisabledFeatures().split(",")) {
                if (notBlank(f)) disabled.add(f.trim());
            }
        }
        disabled.addAll(groupFeatures);
        tenant.setGoogleDisabledFeatures(String.join(",", disabled));
        boolean anyLeft = false;
        for (String feature : ALL_FEATURES) {
            if (!disabled.contains(feature) && notBlank(featureRefreshToken(tenant, feature))) {
                anyLeft = true;
            }
        }
        if (!anyLeft) {
            // Nothing connected any more: drop the orphaned unified grant.
            tenant.setGoogleAccessToken(null);
            tenant.setGoogleRefreshToken(null);
            tenant.setGoogleTokenExpiry(null);
            tenant.setGoogleEmail(null);
            tenant.setGoogleName(null);
            tenant.setGoogleScopes(null);
            tenant.setGoogleDisabledFeatures(null);
        }
        tenantRepository.save(tenant);
    }

    /** Disable one feature locally (legacy endpoint; UI disconnects per group). */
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

    /** Mark a feature disconnected so unified migration never refills it. */
    public static void markDisabled(Tenant tenant, String feature) {
        Set<String> disabled = new LinkedHashSet<String>();
        if (notBlank(tenant.getGoogleDisabledFeatures())) {
            for (String f : tenant.getGoogleDisabledFeatures().split(",")) {
                if (notBlank(f)) disabled.add(f.trim());
            }
        }
        disabled.add(feature);
        tenant.setGoogleDisabledFeatures(String.join(",", disabled));
    }

    public static void clearDisabled(Tenant tenant, String feature) {
        tenant.setGoogleDisabledFeatures(
                removeDisabled(tenant.getGoogleDisabledFeatures(),
                        Arrays.asList(feature)));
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
