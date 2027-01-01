package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.GoogleProperties;
import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.GoogleBusyBlock;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.GoogleBusyBlockRepository;
import com.clinicbot.repository.TenantRepository;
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
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Google Calendar 2-way sync per tenant. OAuth reuses the existing Google
 * redirect URI (/api/oauth/google/callback) with state "gcal:{tenantId}".
 * Tokens are AES-256-GCM encrypted at rest (ModelKeyCrypto), never logged.
 * When GOOGLE_CLIENT_ID/SECRET are not configured every entry point reports
 * not-configured gracefully instead of failing.
 * Push: confirmed bookings -> Google events (create/patch/delete).
 * Pull: freebusy busy intervals -> google_busy_block, blocking slot offers.
 */
@Service
public class GoogleCalendarService {

    private static final Logger log = LoggerFactory.getLogger(GoogleCalendarService.class);
    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String API = "https://www.googleapis.com/calendar/v3";
    private static final String SCOPES =
            "https://www.googleapis.com/auth/calendar.events https://www.googleapis.com/auth/calendar.freebusy"
                    + " " + GoogleAccountInfo.IDENTITY_SCOPES;
    public static final String STATE_PREFIX = "gcal:";
    static final String RECONNECT_MESSAGE =
            "Google Calendar connection expired — reconnect Google Calendar to resume sync.";
    static final String GENERIC_MESSAGE =
            "Google Calendar sync failed — try Sync now, or reconnect Google Calendar if it keeps failing.";

    private final GoogleProperties googleProperties;
    private final AppProperties appProperties;
    private final TenantRepository tenantRepository;
    private final GoogleBusyBlockRepository busyRepo;
    private final ModelKeyCrypto crypto;
    private final RestTemplate restTemplate;

    public GoogleCalendarService(GoogleProperties googleProperties, AppProperties appProperties,
                                 TenantRepository tenantRepository, GoogleBusyBlockRepository busyRepo,
                                 ModelKeyCrypto crypto, RestTemplate restTemplate) {
        this.googleProperties = googleProperties;
        this.appProperties = appProperties;
        this.tenantRepository = tenantRepository;
        this.busyRepo = busyRepo;
        this.crypto = crypto;
        this.restTemplate = restTemplate;
    }

    public boolean configured() {
        return notBlank(googleProperties.getClientId()) && notBlank(googleProperties.getClientSecret());
    }

    public boolean connected(Tenant tenant) {
        return tenant != null && notBlank(tenant.getGcalRefreshToken());
    }

    /**
     * True when Google rejected the refresh token (invalid_grant / revoked /
     * Testing-mode expiry). Also recognises legacy rows where the raw Google
     * error JSON was stored, so existing tenants show the reconnect state
     * immediately instead of green "connected" plus a raw error.
     */
    public boolean needsReconnect(Tenant tenant) {
        return tenant != null && connected(tenant) && isReconnectError(tenant.getGcalSyncError());
    }

    static boolean isReconnectError(String stored) {
        if (stored == null) return false;
        String lower = stored.toLowerCase();
        return RECONNECT_MESSAGE.equals(stored)
                || lower.contains("invalid_grant")
                || lower.contains("token has been expired or revoked");
    }

    /** Stored sync error made safe for the UI: never raw JSON / exception text. */
    public String friendlySyncError(Tenant tenant) {
        if (tenant == null) return null;
        return friendlySyncError(tenant.getGcalSyncError());
    }

    static String friendlySyncError(String stored) {
        if (stored == null || stored.trim().isEmpty()) return null;
        if (isReconnectError(stored)) return RECONNECT_MESSAGE;
        String trimmed = stored.trim();
        // Legacy raw payloads (JSON, <EOL> markers, exception dumps) never reach the UI.
        if (trimmed.contains("{") || trimmed.contains("<EOL>") || trimmed.contains("Exception")
                || trimmed.length() > 220) {
            return GENERIC_MESSAGE;
        }
        return trimmed;
    }

    /** Map any sync failure to a friendly, actionable message. */
    static String classifyError(Exception e) {
        if (e != null && RECONNECT_MESSAGE.equals(e.getMessage())) return RECONNECT_MESSAGE;
        if (e instanceof HttpStatusCodeException) {
            HttpStatusCodeException http = (HttpStatusCodeException) e;
            int status = http.getStatusCode().value();
            String body = "";
            try {
                body = http.getResponseBodyAsString() == null
                        ? "" : http.getResponseBodyAsString().toLowerCase();
            } catch (Exception ignored) {
                // body unavailable; classify by status alone
            }
            if (status == 401 || body.contains("invalid_grant")
                    || body.contains("token has been expired or revoked")) {
                return RECONNECT_MESSAGE;
            }
            return "Google Calendar sync failed (HTTP " + status
                    + ") — try Sync now, or reconnect Google Calendar if it keeps failing.";
        }
        return GENERIC_MESSAGE;
    }

    public String buildAuthUrl(Tenant tenant) {
        if (!configured()) return null;
        try {
            return AUTH_URL
                    + "?client_id=" + enc(googleProperties.getClientId())
                    + "&redirect_uri=" + enc(redirectUri())
                    + "&response_type=code"
                    + "&scope=" + enc(SCOPES)
                    + "&access_type=offline&prompt=consent"
                    + "&state=" + enc(STATE_PREFIX + tenant.getId());
        } catch (Exception e) {
            throw new RuntimeException("Failed to build Google Calendar auth URL", e);
        }
    }

    @SuppressWarnings("unchecked")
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
            throw new RuntimeException("Failed to exchange Google Calendar code for tokens");
        }
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new RuntimeException("Tenant not found"));
        if (resp.get("refresh_token") == null) {
            throw new RuntimeException(
                    "Google did not return a refresh token. Please reconnect and approve access.");
        }
        tenant.setGcalAccessToken(crypto.encrypt(String.valueOf(resp.get("access_token"))));
        tenant.setGcalRefreshToken(crypto.encrypt(String.valueOf(resp.get("refresh_token"))));
        if (resp.get("expires_in") instanceof Number) {
            tenant.setGcalTokenExpiry(Instant.now().plusSeconds(((Number) resp.get("expires_in")).longValue()));
        }
        if (!notBlank(tenant.getGcalCalendarId())) tenant.setGcalCalendarId("primary");
        tenant.setGcalSyncError(null);
        String[] account = GoogleAccountInfo.fetch(restTemplate, String.valueOf(resp.get("access_token")));
        tenant.setGcalEmail(account[0]);
        tenant.setGcalName(account[1]);
        GoogleOAuthService.clearDisabled(tenant, "calendar");
        tenant = tenantRepository.save(tenant);
        try { pullBusy(tenant); } catch (Exception e) { markError(tenant, e); }
        return tenant;
    }

    @Transactional
    public void disconnect(Tenant tenant) {
        tenant.setGcalAccessToken(null);
        tenant.setGcalRefreshToken(null);
        tenant.setGcalTokenExpiry(null);
        tenant.setGcalSyncError(null);
        tenant.setGcalEmail(null);
        tenant.setGcalName(null);
        GoogleOAuthService.markDisabled(tenant, "calendar");
        tenantRepository.save(tenant);
        busyRepo.deleteByTenantId(tenant.getId());
    }

    /** Push a confirmed booking to Google; stores the event id. No-op when not connected. */
    public void pushEvent(Tenant tenant, BookingRequest booking) {
        if (!configured() || !connected(tenant) || needsReconnect(tenant)
                || booking.getSlotStart() == null) return;
        try {
            String token = validAccessToken(tenant);
            Map<String, Object> body = eventBody(booking);
            String cal = calendarId(tenant);
            Map<String, Object> resp;
            if (notBlank(booking.getGoogleEventId())) {
                resp = exchange(HttpMethod.PATCH,
                        API + "/calendars/" + enc(cal) + "/events/" + enc(booking.getGoogleEventId()),
                        token, body);
            } else {
                resp = exchange(HttpMethod.POST, API + "/calendars/" + enc(cal) + "/events", token, body);
            }
            if (resp != null && resp.get("id") != null) {
                booking.setGoogleEventId(String.valueOf(resp.get("id")));
            }
            markSynced(tenant);
        } catch (Exception e) {
            markError(tenant, e);
            log.warn("Google Calendar push failed tenant={} booking={}: {}",
                    tenant.getCode(), booking.getId(), classifyError(e));
        }
    }

    public void deleteEvent(Tenant tenant, BookingRequest booking) {
        if (!configured() || !connected(tenant) || needsReconnect(tenant)
                || !notBlank(booking.getGoogleEventId())) return;
        try {
            String token = validAccessToken(tenant);
            exchange(HttpMethod.DELETE,
                    API + "/calendars/" + enc(calendarId(tenant)) + "/events/" + enc(booking.getGoogleEventId()),
                    token, null);
            booking.setGoogleEventId(null);
            markSynced(tenant);
        } catch (Exception e) {
            markError(tenant, e);
            log.warn("Google Calendar delete failed tenant={} booking={}: {}",
                    tenant.getCode(), booking.getId(), classifyError(e));
        }
    }

    /** Pull freebusy for the next 30 days into google_busy_block. Returns block count. */
    @SuppressWarnings("unchecked")
    @Transactional
    public int pullBusy(Tenant tenant) {
        // Expired/revoked token: do not keep hammering Google hourly or on
        // every booking. Sync stays paused (stale) until the tenant reconnects,
        // which clears the error in handleCallback.
        if (!configured() || !connected(tenant) || needsReconnect(tenant)) return 0;
        String token = validAccessToken(tenant);
        Instant from = Instant.now();
        Instant to = from.plusSeconds(30L * 86400L);
        Map<String, Object> item = new LinkedHashMap<String, Object>();
        item.put("id", calendarId(tenant));
        List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
        items.add(item);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("timeMin", DateTimeFormatter.ISO_INSTANT.format(from));
        body.put("timeMax", DateTimeFormatter.ISO_INSTANT.format(to));
        body.put("timeZone", "Asia/Kuala_Lumpur");
        body.put("items", items);
        Map<String, Object> resp = exchange(HttpMethod.POST, API + "/freeBusy", token, body);
        List<GoogleBusyBlock> blocks = new ArrayList<GoogleBusyBlock>();
        if (resp != null && resp.get("calendars") instanceof Map) {
            Map<String, Object> calendars = (Map<String, Object>) resp.get("calendars");
            for (Object calObj : calendars.values()) {
                if (!(calObj instanceof Map)) continue;
                Object busyObj = ((Map<String, Object>) calObj).get("busy");
                if (!(busyObj instanceof List)) continue;
                for (Object b : (List<Object>) busyObj) {
                    if (!(b instanceof Map)) continue;
                    Map<String, Object> m = (Map<String, Object>) b;
                    try {
                        GoogleBusyBlock block = new GoogleBusyBlock();
                        block.setTenantId(tenant.getId());
                        block.setStartAt(Instant.parse(String.valueOf(m.get("start"))));
                        block.setEndAt(Instant.parse(String.valueOf(m.get("end"))));
                        blocks.add(block);
                    } catch (Exception ignored) {
                        // skip malformed interval
                    }
                }
            }
        }
        busyRepo.deleteByTenantId(tenant.getId());
        busyRepo.saveAll(blocks);
        markSynced(tenant);
        return blocks.size();
    }

    @Scheduled(fixedDelay = 3600000L, initialDelay = 180000L)
    public void hourlyPull() {
        if (!configured()) return;
        for (Tenant tenant : tenantRepository.findAll()) {
            if (!connected(tenant)) continue;
            try { pullBusy(tenant); } catch (Exception e) { markError(tenant, e); }
        }
    }

    private Map<String, Object> eventBody(BookingRequest booking) {
        Instant end = booking.getSlotEnd() != null ? booking.getSlotEnd()
                : booking.getSlotStart().plusSeconds(3600L);
        Map<String, Object> start = new LinkedHashMap<String, Object>();
        start.put("dateTime", DateTimeFormatter.ISO_INSTANT.format(booking.getSlotStart()));
        start.put("timeZone", "Asia/Kuala_Lumpur");
        Map<String, Object> endMap = new LinkedHashMap<String, Object>();
        endMap.put("dateTime", DateTimeFormatter.ISO_INSTANT.format(end));
        endMap.put("timeZone", "Asia/Kuala_Lumpur");
        StringBuilder desc = new StringBuilder("Booked via AntcoreAI. Status: ").append(booking.getStatus());
        if (notBlank(booking.getPhone())) desc.append("\nPhone: ").append(booking.getPhone());
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("summary", (notBlank(booking.getTreatment()) ? booking.getTreatment() : "Appointment")
                + (notBlank(booking.getName()) ? " — " + booking.getName() : ""));
        body.put("description", desc.toString());
        body.put("start", start);
        body.put("end", endMap);
        return body;
    }

    @SuppressWarnings("unchecked")
    private String validAccessToken(Tenant tenant) {
        boolean expiryUnknownOrNear = tenant.getGcalTokenExpiry() == null
                || Instant.now().isAfter(tenant.getGcalTokenExpiry().minusSeconds(60));
        if (expiryUnknownOrNear && notBlank(tenant.getGcalRefreshToken())) {
            MultiValueMap<String, String> params = new LinkedMultiValueMap<String, String>();
            params.add("client_id", googleProperties.getClientId());
            params.add("client_secret", googleProperties.getClientSecret());
            params.add("refresh_token", crypto.decrypt(tenant.getGcalRefreshToken()));
            params.add("grant_type", "refresh_token");
            Map<String, Object> resp;
            try {
                resp = postForm(TOKEN_URL, params);
            } catch (HttpStatusCodeException e) {
                // invalid_grant: refresh token expired/revoked. While the Google
                // OAuth app is in Testing mode Google expires refresh tokens
                // after about 7 days; reconnecting (prompt=consent) restores it.
                throw new IllegalStateException(classifyError(e));
            }
            if (resp == null || resp.get("access_token") == null) {
                throw new IllegalStateException(RECONNECT_MESSAGE);
            }
            tenant.setGcalAccessToken(crypto.encrypt(String.valueOf(resp.get("access_token"))));
            if (resp.get("refresh_token") != null) {
                tenant.setGcalRefreshToken(crypto.encrypt(String.valueOf(resp.get("refresh_token"))));
            }
            if (resp.get("expires_in") instanceof Number) {
                tenant.setGcalTokenExpiry(Instant.now().plusSeconds(((Number) resp.get("expires_in")).longValue()));
            }
            tenantRepository.save(tenant);
        }
        return crypto.decrypt(tenant.getGcalAccessToken());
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
        return restTemplate.exchange(url, method, new HttpEntity<Map<String, Object>>(body, headers), Map.class).getBody();
    }

    private String redirectUri() {
        return appProperties.getPublicBaseUrl() + "/api/oauth/google/callback";
    }

    private String calendarId(Tenant tenant) {
        return notBlank(tenant.getGcalCalendarId()) ? tenant.getGcalCalendarId() : "primary";
    }

    private void markSynced(Tenant tenant) {
        tenant.setGcalLastSyncAt(Instant.now());
        tenant.setGcalSyncError(null);
        tenantRepository.save(tenant);
    }

    private void markError(Tenant tenant, Exception e) {
        String msg = classifyError(e);
        log.warn("Google Calendar sync error tenant={}: {}", tenant.getCode(), msg);
        tenant.setGcalSyncError(msg);
        try { tenantRepository.save(tenant); } catch (Exception ignored) { }
    }

    private static boolean notBlank(String s) { return s != null && !s.trim().isEmpty(); }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); }
        catch (Exception e) { return s; }
    }
}
