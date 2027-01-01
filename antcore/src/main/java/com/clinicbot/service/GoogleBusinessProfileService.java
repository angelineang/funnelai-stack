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

import java.net.URLEncoder;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Google Business Profile (GBP) per company, read-only in practice.
 *
 * Google offers no narrower read-only scope for GBP, so OAuth requests
 * business.manage — but this service only ever calls GET (read) endpoints:
 * accounts, locations, reviews, performance metrics, search keywords.
 * It never edits the profile or replies to reviews.
 *
 * OAuth reuses the platform Google client (GOOGLE_CLIENT_ID/SECRET) and the
 * existing redirect URI (/api/oauth/google/callback) with state
 * "gbp:{tenantId}". Tokens are AES-256-GCM encrypted at rest
 * (ModelKeyCrypto), never logged or returned, and separate from the
 * Search Console / Calendar tokens.
 *
 * GBP APIs need Google access approval: a fresh Google Cloud project has
 * quota 0 and every call fails until approved. That state is detected and
 * surfaced honestly instead of showing fake or empty data.
 *
 * Data syncs into a DB cache (daily + manual Refresh); Analytics reads the
 * cache and never calls Google on page load.
 */
@Service
public class GoogleBusinessProfileService {

    private static final Logger log = LoggerFactory.getLogger(GoogleBusinessProfileService.class);
    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String ACCOUNTS_API = "https://mybusinessaccountmanagement.googleapis.com/v1";
    private static final String INFO_API = "https://mybusinessbusinessinformation.googleapis.com/v1";
    private static final String PERFORMANCE_API = "https://businessprofileperformance.googleapis.com/v1";
    private static final String REVIEWS_API = "https://mybusiness.googleapis.com/v4";
    public static final String SCOPE = "https://www.googleapis.com/auth/business.manage";
    public static final String STATE_PREFIX = "gbp:";
    static final String RECONNECT_MESSAGE =
            "Google Business Profile access expired or was revoked — please reconnect.";
    static final String APPROVAL_MESSAGE =
            "Google Business Profile API access is not yet approved for this Google Cloud project "
            + "(quota is 0 until Google approves the access request). Enable the Business Profile APIs, "
            + "submit the GBP API access request, then click Refresh. No data is shown until approval.";
    static final String NO_ACCESS_MESSAGE =
            "The connected Google account has no access to a Google Business Profile location. "
            + "Connect with the Google account that owns or manages the business profile.";
    static final String SCOPE_NOTE =
            "Google has no read-only scope for Business Profile, so connecting requests business.manage; "
            + "AntcoreAI only reads rating, reviews, performance and search keywords — it never edits your profile or replies to reviews.";

    private static final String[] METRICS = {
            "BUSINESS_IMPRESSIONS_DESKTOP_MAPS", "BUSINESS_IMPRESSIONS_DESKTOP_SEARCH",
            "BUSINESS_IMPRESSIONS_MOBILE_MAPS", "BUSINESS_IMPRESSIONS_MOBILE_SEARCH",
            "WEBSITE_CLICKS", "CALL_CLICKS", "BUSINESS_DIRECTION_REQUESTS",
            "BUSINESS_CONVERSATIONS", "BUSINESS_BOOKINGS"
    };

    private final GoogleProperties googleProperties;
    private final AppProperties appProperties;
    private final TenantRepository tenantRepository;
    private final ModelKeyCrypto crypto;
    private final RestTemplate restTemplate;
    private final ObjectMapper mapper = new ObjectMapper();

    public GoogleBusinessProfileService(GoogleProperties googleProperties, AppProperties appProperties,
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
        return tenant != null && notBlank(tenant.getGbpRefreshToken());
    }

    public String buildAuthUrl(Tenant tenant) {
        if (!configured()) return null;
        return AUTH_URL
                + "?client_id=" + enc(googleProperties.getClientId())
                + "&redirect_uri=" + enc(redirectUri())
                + "&response_type=code"
                + "&scope=" + enc(SCOPE + " " + GoogleAccountInfo.IDENTITY_SCOPES)
                + "&access_type=offline&prompt=consent"
                + "&state=" + enc(STATE_PREFIX + tenant.getId());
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
            throw new RuntimeException("Failed to exchange Google Business Profile code for tokens");
        }
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new RuntimeException("Tenant not found"));
        tenant.setGbpAccessToken(crypto.encrypt(String.valueOf(resp.get("access_token"))));
        if (resp.get("refresh_token") != null) {
            tenant.setGbpRefreshToken(crypto.encrypt(String.valueOf(resp.get("refresh_token"))));
        }
        if (!notBlank(tenant.getGbpRefreshToken())) {
            throw new RuntimeException("Google did not return a refresh token. Please reconnect and approve access.");
        }
        if (resp.get("expires_in") instanceof Number) {
            tenant.setGbpTokenExpiry(Instant.now().plusSeconds(((Number) resp.get("expires_in")).longValue()));
        }
        tenant.setGbpSyncError(null);
        String[] account = GoogleAccountInfo.fetch(restTemplate, String.valueOf(resp.get("access_token")));
        tenant.setGbpEmail(account[0]);
        tenant.setGbpName(account[1]);
        GoogleOAuthService.clearDisabled(tenant, "gbp");
        tenant = tenantRepository.save(tenant);
        try {
            List<Map<String, Object>> locations = listLocations(tenant);
            Map<String, Object> picked = pickLocation(locations, tenant.getName(), tenant.getBusinessWebsite());
            if (picked != null) {
                applyLocation(tenant, picked);
                tenantRepository.save(tenant);
                sync(tenant);
            } else if (locations.isEmpty()) {
                tenant.setGbpSyncError(NO_ACCESS_MESSAGE);
                tenantRepository.save(tenant);
            }
        } catch (Exception e) {
            markError(tenant, e);
        }
        return tenant;
    }

    @Transactional
    public void disconnect(Tenant tenant) {
        tenant.setGbpAccessToken(null);
        tenant.setGbpRefreshToken(null);
        tenant.setGbpTokenExpiry(null);
        tenant.setGbpAccount(null);
        tenant.setGbpLocation(null);
        tenant.setGbpLocationTitle(null);
        tenant.setGbpLastSyncAt(null);
        tenant.setGbpSyncError(null);
        tenant.setGbpCacheJson(null);
        tenant.setGbpEmail(null);
        tenant.setGbpName(null);
        GoogleOAuthService.markDisabled(tenant, "gbp");
        tenantRepository.save(tenant);
    }

    /** All locations the connected Google account can access, across accounts. */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listLocations(Tenant tenant) {
        String token = validAccessToken(tenant);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        String accountPage = null;
        for (int accountRound = 0; accountRound < 10; accountRound++) {
            String url = ACCOUNTS_API + "/accounts?pageSize=20"
                    + (accountPage == null ? "" : "&pageToken=" + enc(accountPage));
            Map<String, Object> body = exchange(url, token);
            Object accounts = body == null ? null : body.get("accounts");
            if (accounts instanceof List) {
                for (Object item : (List<Object>) accounts) {
                    if (!(item instanceof Map)) continue;
                    Map<String, Object> account = (Map<String, Object>) item;
                    String accountName = str(account.get("name"));
                    if (accountName == null) continue;
                    String locationPage = null;
                    for (int round = 0; round < 10; round++) {
                        String locUrl = INFO_API + "/" + accountName + "/locations"
                                + "?readMask=" + enc("name,title,websiteUri,storefrontAddress")
                                + "&pageSize=100"
                                + (locationPage == null ? "" : "&pageToken=" + enc(locationPage));
                        Map<String, Object> locBody = exchange(locUrl, token);
                        Object locations = locBody == null ? null : locBody.get("locations");
                        if (locations instanceof List) {
                            for (Object locItem : (List<Object>) locations) {
                                if (!(locItem instanceof Map)) continue;
                                Map<String, Object> loc = (Map<String, Object>) locItem;
                                if (loc.get("name") == null) continue;
                                Map<String, Object> row = new LinkedHashMap<String, Object>();
                                row.put("account", accountName);
                                row.put("accountName", str(account.get("accountName")));
                                row.put("location", String.valueOf(loc.get("name")));
                                row.put("title", str(loc.get("title")));
                                row.put("websiteUri", str(loc.get("websiteUri")));
                                out.add(row);
                            }
                        }
                        locationPage = locBody == null ? null : str(locBody.get("nextPageToken"));
                        if (locationPage == null) break;
                    }
                }
            }
            accountPage = body == null ? null : str(body.get("nextPageToken"));
            if (accountPage == null) break;
        }
        return out;
    }

    @Transactional
    public Map<String, Object> selectLocation(Tenant tenant, String account, String location) {
        Map<String, Object> match = null;
        for (Map<String, Object> row : listLocations(tenant)) {
            if (String.valueOf(row.get("location")).equals(location)
                    && (account == null || account.equals(String.valueOf(row.get("account"))))) {
                match = row;
            }
        }
        if (match == null) {
            throw new IllegalArgumentException(
                    "That Business Profile location is not available for the connected Google account.");
        }
        applyLocation(tenant, match);
        tenant.setGbpCacheJson(null);
        tenant.setGbpLastSyncAt(null);
        tenantRepository.save(tenant);
        return sync(tenant);
    }

    private void applyLocation(Tenant tenant, Map<String, Object> row) {
        tenant.setGbpAccount(String.valueOf(row.get("account")));
        tenant.setGbpLocation(String.valueOf(row.get("location")));
        tenant.setGbpLocationTitle(str(row.get("title")));
    }

    @Transactional
    public Map<String, Object> sync(Tenant tenant) {
        if (!connected(tenant)) return view(tenant);
        if (!notBlank(tenant.getGbpLocation()) || !notBlank(tenant.getGbpAccount())) {
            try {
                List<Map<String, Object>> locations = listLocations(tenant);
                Map<String, Object> picked = pickLocation(locations, tenant.getName(), tenant.getBusinessWebsite());
                if (picked == null) {
                    tenant.setGbpSyncError(locations.isEmpty() ? NO_ACCESS_MESSAGE
                            : "Connected — choose a Business Profile location to start syncing.");
                    tenantRepository.save(tenant);
                    return view(tenant);
                }
                applyLocation(tenant, picked);
                tenantRepository.save(tenant);
            } catch (Exception e) {
                markError(tenant, e);
                return view(tenant);
            }
        }
        String token;
        try {
            token = validAccessToken(tenant);
        } catch (Exception e) {
            markError(tenant, e);
            return view(tenant);
        }
        Map<String, Object> cache = new LinkedHashMap<String, Object>();
        cache.put("locationTitle", tenant.getGbpLocationTitle());
        List<String> sectionErrors = new ArrayList<String>();
        Exception firstFailure = null;
        try {
            cache.putAll(reviews(token, tenant));
        } catch (Exception e) {
            firstFailure = e;
            sectionErrors.add("reviews");
        }
        try {
            cache.put("performance", performance(token, tenant));
        } catch (Exception e) {
            if (firstFailure == null) firstFailure = e;
            sectionErrors.add("performance");
        }
        try {
            cache.put("keywords", keywords(token, tenant));
        } catch (Exception e) {
            if (firstFailure == null) firstFailure = e;
            sectionErrors.add("search keywords");
        }
        if (sectionErrors.size() == 3 && firstFailure != null) {
            // Nothing loaded — keep any old cache, surface the classified error.
            markError(tenant, firstFailure);
            return view(tenant);
        }
        try {
            cache.put("sectionErrors", sectionErrors);
            tenant.setGbpCacheJson(mapper.writeValueAsString(cache));
            tenant.setGbpLastSyncAt(Instant.now());
            tenant.setGbpSyncError(sectionErrors.isEmpty() ? null
                    : "Some Business Profile data could not load (" + join(sectionErrors) + ") — try Refresh.");
            tenantRepository.save(tenant);
        } catch (Exception e) {
            markError(tenant, e);
        }
        return view(tenant);
    }

    /** Daily midnight KL (00:04, staggered after GSC 00:02). */
    @Scheduled(cron = "0 4 0 * * *", zone = "Asia/Kuala_Lumpur")
    public void dailySync() {
        if (!configured()) return;
        for (Tenant tenant : tenantRepository.findByGbpRefreshTokenIsNotNull()) {
            if (!notBlank(tenant.getGbpLocation())) continue;
            try {
                sync(tenant);
            } catch (Exception e) {
                log.warn("GBP daily sync failed for tenant {}", tenant.getCode());
            }
        }
    }

    public Map<String, Object> view(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        Map<String, Object> cache = readCache(tenant);
        if (cache != null) out.putAll(cache);
        if (out.get("reviews") == null) out.put("reviews", Collections.emptyList());
        if (out.get("keywords") == null) out.put("keywords", Collections.emptyList());
        String error = tenant == null ? null : tenant.getGbpSyncError();
        // Legacy rows must never show raw Google JSON / <EOL> markers.
        if (error != null && (error.contains("{") || error.contains("<EOL>"))) {
            error = error.toLowerCase().contains("invalid_grant") ? RECONNECT_MESSAGE : "Business Profile sync failed — try Refresh.";
        }
        out.put("configured", configured());
        out.put("connected", connected(tenant));
        out.put("account", tenant == null ? null : tenant.getGbpAccount());
        out.put("location", tenant == null ? null : tenant.getGbpLocation());
        out.put("locationTitle", tenant == null ? null : tenant.getGbpLocationTitle());
        out.put("lastSyncAt", tenant == null || tenant.getGbpLastSyncAt() == null
                ? null : tenant.getGbpLastSyncAt().toString());
        out.put("syncError", error);
        out.put("needsReconnect", RECONNECT_MESSAGE.equals(error));
        out.put("needsApproval", APPROVAL_MESSAGE.equals(error));
        out.put("noAccess", NO_ACCESS_MESSAGE.equals(error));
        out.put("needsLocationPick", connected(tenant) && !notBlank(tenant.getGbpLocation())
                && !APPROVAL_MESSAGE.equals(error) && !NO_ACCESS_MESSAGE.equals(error));
        out.put("connectedEmail", connected(tenant) ? tenant.getGbpEmail() : null);
        out.put("connectedName", connected(tenant) ? tenant.getGbpName() : null);
        out.put("scopeNote", SCOPE_NOTE);
        if (!configured()) {
            out.put("note", "Google Business Profile is not configured on the server yet. "
                    + "Set GOOGLE_CLIENT_ID and GOOGLE_CLIENT_SECRET in the server .env, enable the "
                    + "Business Profile APIs, add scope " + SCOPE + " to the OAuth consent screen, "
                    + "and add redirect URI " + redirectUri() + " in Google Cloud Console.");
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> reviews(String token, Tenant tenant) {
        String url = REVIEWS_API + "/" + tenant.getGbpAccount() + "/" + tenant.getGbpLocation()
                + "/reviews?pageSize=50&orderBy=" + enc("updateTime desc");
        Map<String, Object> body = exchange(url, token);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        Map<String, Object> rating = new LinkedHashMap<String, Object>();
        rating.put("average", body == null ? null : round1(body.get("averageRating")));
        rating.put("total", body == null ? 0L : roundLong(body.get("totalReviewCount")));
        out.put("rating", rating);
        List<Map<String, Object>> reviews = new ArrayList<Map<String, Object>>();
        Object list = body == null ? null : body.get("reviews");
        if (list instanceof List) {
            for (Object item : (List<Object>) list) {
                if (!(item instanceof Map)) continue;
                Map<String, Object> review = (Map<String, Object>) item;
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                Object reviewer = review.get("reviewer");
                row.put("author", reviewer instanceof Map
                        ? str(((Map<String, Object>) reviewer).get("displayName")) : null);
                row.put("stars", stars(str(review.get("starRating"))));
                row.put("comment", str(review.get("comment")));
                row.put("createTime", str(review.get("createTime")));
                row.put("updateTime", str(review.get("updateTime")));
                Object reply = review.get("reviewReply");
                row.put("hasReply", reply instanceof Map);
                row.put("replyComment", reply instanceof Map
                        ? str(((Map<String, Object>) reply).get("comment")) : null);
                reviews.add(row);
                if (reviews.size() >= 20) break;
            }
        }
        out.put("reviews", reviews);
        return out;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> performance(String token, Tenant tenant) {
        LocalDate end = LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur")).minusDays(1);
        LocalDate start = end.minusDays(27);
        StringBuilder url = new StringBuilder(PERFORMANCE_API + "/" + tenant.getGbpLocation()
                + ":fetchMultiDailyMetricsTimeSeries?");
        for (String metric : METRICS) {
            url.append("dailyMetrics=").append(metric).append('&');
        }
        url.append("dailyRange.start_date.year=").append(start.getYear())
                .append("&dailyRange.start_date.month=").append(start.getMonthValue())
                .append("&dailyRange.start_date.day=").append(start.getDayOfMonth())
                .append("&dailyRange.end_date.year=").append(end.getYear())
                .append("&dailyRange.end_date.month=").append(end.getMonthValue())
                .append("&dailyRange.end_date.day=").append(end.getDayOfMonth());
        Map<String, Object> body = exchange(url.toString(), token);
        Map<String, Object> metrics = new LinkedHashMap<String, Object>();
        // Per-day series for the trend graph, aggregated from the same
        // datedValues already fetched (no extra API call).
        Map<String, long[]> byDay = new java.util.TreeMap<String, long[]>();
        for (String metric : METRICS) metrics.put(metric, 0L);
        Object multi = body == null ? null : body.get("multiDailyMetricTimeSeries");
        if (multi instanceof List) {
            for (Object group : (List<Object>) multi) {
                if (!(group instanceof Map)) continue;
                Object series = ((Map<String, Object>) group).get("dailyMetricTimeSeries");
                if (!(series instanceof List)) continue;
                for (Object item : (List<Object>) series) {
                    if (!(item instanceof Map)) continue;
                    Map<String, Object> entry = (Map<String, Object>) item;
                    String metric = str(entry.get("dailyMetric"));
                    if (metric == null || !metrics.containsKey(metric)) continue;
                    long total = 0L;
                    Object timeSeries = entry.get("timeSeries");
                    Object dated = timeSeries instanceof Map
                            ? ((Map<String, Object>) timeSeries).get("datedValues") : null;
                    if (dated instanceof List) {
                        for (Object dv : (List<Object>) dated) {
                            if (dv instanceof Map) {
                                long value = roundLong(((Map<String, Object>) dv).get("value"));
                                total += value;
                                String day = datedValueDate(((Map<String, Object>) dv).get("date"));
                                if (day != null) {
                                    long[] bucket = byDay.get(day);
                                    if (bucket == null) { bucket = new long[4]; byDay.put(day, bucket); }
                                    if (metric.startsWith("BUSINESS_IMPRESSIONS_")) bucket[0] += value;
                                    else if ("CALL_CLICKS".equals(metric)) bucket[1] += value;
                                    else if ("WEBSITE_CLICKS".equals(metric)) bucket[2] += value;
                                    else if ("BUSINESS_DIRECTION_REQUESTS".equals(metric)) bucket[3] += value;
                                }
                            }
                        }
                    }
                    metrics.put(metric, total);
                }
            }
        }
        long impressions = 0L;
        for (String metric : METRICS) {
            if (metric.startsWith("BUSINESS_IMPRESSIONS_")) {
                impressions += ((Number) metrics.get(metric)).longValue();
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("startDate", start.toString());
        out.put("endDate", end.toString());
        out.put("metrics", metrics);
        out.put("impressionsTotal", impressions);
        List<Map<String, Object>> dailySeries = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, long[]> e : byDay.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("date", e.getKey());
            row.put("views", e.getValue()[0]);
            row.put("calls", e.getValue()[1]);
            row.put("websiteClicks", e.getValue()[2]);
            row.put("directionRequests", e.getValue()[3]);
            dailySeries.add(row);
        }
        out.put("dailySeries", dailySeries);
        return out;
    }

    /** GBP datedValue date {year,month,day} -> ISO date, or null if absent. */
    @SuppressWarnings("unchecked")
    static String datedValueDate(Object date) {
        if (!(date instanceof Map)) return null;
        Map<String, Object> d = (Map<String, Object>) date;
        if (!(d.get("year") instanceof Number) || !(d.get("month") instanceof Number)
                || !(d.get("day") instanceof Number)) return null;
        try {
            return LocalDate.of(((Number) d.get("year")).intValue(),
                    ((Number) d.get("month")).intValue(),
                    ((Number) d.get("day")).intValue()).toString();
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> keywords(String token, Tenant tenant) {
        YearMonth end = YearMonth.now(ZoneId.of("Asia/Kuala_Lumpur")).minusMonths(1);
        YearMonth start = end.minusMonths(2);
        String url = PERFORMANCE_API + "/" + tenant.getGbpLocation()
                + "/searchkeywords/impressions/monthly"
                + "?monthlyRange.start_month.year=" + start.getYear()
                + "&monthlyRange.start_month.month=" + start.getMonthValue()
                + "&monthlyRange.end_month.year=" + end.getYear()
                + "&monthlyRange.end_month.month=" + end.getMonthValue()
                + "&pageSize=100";
        Map<String, Object> body = exchange(url, token);
        Map<String, Map<String, Object>> byKeyword = new LinkedHashMap<String, Map<String, Object>>();
        Object list = body == null ? null : body.get("searchKeywordsCounts");
        if (list instanceof List) {
            for (Object item : (List<Object>) list) {
                if (!(item instanceof Map)) continue;
                Map<String, Object> entry = (Map<String, Object>) item;
                String keyword = str(entry.get("searchKeyword"));
                if (keyword == null) continue;
                Object insights = entry.get("insightsValue");
                Long value = null;
                Long threshold = null;
                if (insights instanceof Map) {
                    Map<String, Object> iv = (Map<String, Object>) insights;
                    if (iv.get("value") != null) value = roundLong(iv.get("value"));
                    if (iv.get("threshold") != null) threshold = roundLong(iv.get("threshold"));
                }
                Map<String, Object> existing = byKeyword.get(keyword.toLowerCase());
                if (existing == null) {
                    existing = new LinkedHashMap<String, Object>();
                    existing.put("keyword", keyword);
                    existing.put("impressions", 0L);
                    existing.put("threshold", null);
                    byKeyword.put(keyword.toLowerCase(), existing);
                }
                if (value != null) {
                    existing.put("impressions",
                            ((Number) existing.get("impressions")).longValue() + value.longValue());
                } else if (threshold != null && existing.get("threshold") == null) {
                    // Low-volume keywords report only a threshold ("<15"); never sum it as a count.
                    existing.put("threshold", threshold);
                }
            }
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>(byKeyword.values());
        Collections.sort(out, new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                long av = ((Number) a.get("impressions")).longValue();
                long bv = ((Number) b.get("impressions")).longValue();
                return av == bv ? 0 : (av > bv ? -1 : 1);
            }
        });
        return out.size() > 20 ? new ArrayList<Map<String, Object>>(out.subList(0, 20)) : out;
    }

    private String validAccessToken(Tenant tenant) {
        if (!connected(tenant)) {
            throw new IllegalStateException(RECONNECT_MESSAGE);
        }
        if (tenant.getGbpTokenExpiry() != null
                && Instant.now().isAfter(tenant.getGbpTokenExpiry().minusSeconds(60))) {
            MultiValueMap<String, String> params = new LinkedMultiValueMap<String, String>();
            params.add("client_id", googleProperties.getClientId());
            params.add("client_secret", googleProperties.getClientSecret());
            params.add("refresh_token", crypto.decrypt(tenant.getGbpRefreshToken()));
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
            tenant.setGbpAccessToken(crypto.encrypt(String.valueOf(resp.get("access_token"))));
            if (resp.get("expires_in") instanceof Number) {
                tenant.setGbpTokenExpiry(Instant.now().plusSeconds(((Number) resp.get("expires_in")).longValue()));
            }
            tenantRepository.save(tenant);
        }
        return crypto.decrypt(tenant.getGbpAccessToken());
    }

    private void markError(Tenant tenant, Exception e) {
        String message = classify(e);
        log.warn("GBP sync error for tenant {}: {}", tenant.getCode(), message);
        tenant.setGbpSyncError(message);
        tenantRepository.save(tenant);
    }

    /** Map a Google failure to an honest, actionable state. */
    public static String classify(Exception e) {
        if (RECONNECT_MESSAGE.equals(e.getMessage())) return RECONNECT_MESSAGE;
        if (e instanceof HttpClientErrorException) {
            HttpClientErrorException http = (HttpClientErrorException) e;
            int status = http.getStatusCode().value();
            String body = "";
            try {
                body = http.getResponseBodyAsString() == null ? "" : http.getResponseBodyAsString().toLowerCase();
            } catch (Exception ignored) {
                // body unavailable; classify by status alone
            }
            if (status == 401 || body.contains("invalid_grant")) return RECONNECT_MESSAGE;
            if (status == 429 || body.contains("quota") || body.contains("resource_exhausted")
                    || body.contains("has not been used") || body.contains("is disabled")
                    || body.contains("service_disabled")) {
                return APPROVAL_MESSAGE;
            }
            if (status == 403) return NO_ACCESS_MESSAGE;
            return "Business Profile sync failed (HTTP " + status + ") — try Refresh.";
        }
        return "Business Profile sync failed — try Refresh.";
    }

    private Map<String, Object> readCache(Tenant tenant) {
        if (tenant == null || !notBlank(tenant.getGbpCacheJson())) return null;
        try {
            return mapper.readValue(tenant.getGbpCacheJson(),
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
    private Map<String, Object> exchange(String url, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return restTemplate.exchange(url, HttpMethod.GET,
                new HttpEntity<Map<String, Object>>(null, headers), Map.class).getBody();
    }

    private String redirectUri() {
        return appProperties.getPublicBaseUrl() + "/api/oauth/google/callback";
    }

    static Map<String, Object> pickLocation(List<Map<String, Object>> locations,
                                            String tenantName, String businessWebsite) {
        if (locations == null || locations.isEmpty()) return null;
        String host = GoogleSearchConsoleService.hostOf(businessWebsite);
        if (host != null) {
            for (Map<String, Object> row : locations) {
                if (host.equals(GoogleSearchConsoleService.hostOf(str(row.get("websiteUri"))))) return row;
            }
        }
        String name = normalize(tenantName);
        if (name != null) {
            for (Map<String, Object> row : locations) {
                if (name.equals(normalize(str(row.get("title"))))) return row;
            }
            for (Map<String, Object> row : locations) {
                String title = normalize(str(row.get("title")));
                if (title != null && (title.contains(name) || name.contains(title))) return row;
            }
        }
        if (locations.size() == 1) return locations.get(0);
        return null;
    }

    private static String normalize(String value) {
        if (!notBlank(value)) return null;
        String v = value.toLowerCase().replaceAll("[^a-z0-9]+", " ").trim();
        return v.isEmpty() ? null : v;
    }

    static Integer stars(String starRating) {
        if (starRating == null) return null;
        switch (starRating) {
            case "ONE": return 1;
            case "TWO": return 2;
            case "THREE": return 3;
            case "FOUR": return 4;
            case "FIVE": return 5;
            default: return null;
        }
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(part);
        }
        return sb.toString();
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static long roundLong(Object value) {
        if (value instanceof Number) return Math.round(((Number) value).doubleValue());
        if (value instanceof String) {
            try {
                return Math.round(Double.parseDouble(((String) value).trim()));
            } catch (Exception e) {
                return 0L;
            }
        }
        return 0L;
    }

    private static Double round1(Object value) {
        double parsed;
        if (value instanceof Number) {
            parsed = ((Number) value).doubleValue();
        } else if (value instanceof String) {
            try {
                parsed = Double.parseDouble(((String) value).trim());
            } catch (Exception e) {
                return null;
            }
        } else {
            return null;
        }
        return Math.round(parsed * 10.0d) / 10.0d;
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
