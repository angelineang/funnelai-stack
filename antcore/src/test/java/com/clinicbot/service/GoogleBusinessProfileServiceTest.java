package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.GoogleProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GoogleBusinessProfileServiceTest {

    private TenantRepository repo;
    private RestTemplate rest;
    private ModelKeyCrypto crypto;
    private GoogleBusinessProfileService service;
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        repo = mock(TenantRepository.class);
        rest = mock(RestTemplate.class);
        crypto = new ModelKeyCrypto("test-encryption-secret-123", "fallback-secret-123");
        GoogleProperties google = new GoogleProperties();
        google.setClientId("client-id");
        google.setClientSecret("client-secret");
        AppProperties app = new AppProperties();
        app.setPublicBaseUrl("https://antcore.ai");
        service = new GoogleBusinessProfileService(google, app, repo, crypto, rest);
        tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("nuvo");
        tenant.setName("Nuvo Clinic");
        tenant.setBusinessWebsite("https://www.nuvoclinic.com.my/");
        when(repo.save(any(Tenant.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private void connect() {
        tenant.setGbpAccessToken(crypto.encrypt("access-token"));
        tenant.setGbpRefreshToken(crypto.encrypt("refresh-token"));
        tenant.setGbpTokenExpiry(Instant.now().plusSeconds(3600));
        tenant.setGbpAccount("accounts/111");
        tenant.setGbpLocation("locations/222");
        tenant.setGbpLocationTitle("Nuvo Clinic");
    }

    private Map<String, Object> loc(String title, String website) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("account", "accounts/111");
        row.put("location", "locations/" + title.hashCode());
        row.put("title", title);
        row.put("websiteUri", website);
        return row;
    }

    @SuppressWarnings("unchecked")
    private void stubGoogle() {
        when(rest.exchange(anyString(), any(HttpMethod.class), any(HttpEntity.class), eq(Map.class)))
                .thenAnswer(inv -> {
                    String url = inv.getArgument(0);
                    Map<String, Object> body = new LinkedHashMap<String, Object>();
                    if (url.contains("/reviews")) {
                        Map<String, Object> reviewer = new LinkedHashMap<String, Object>();
                        reviewer.put("displayName", "Melvis Ho");
                        Map<String, Object> review = new LinkedHashMap<String, Object>();
                        review.put("reviewer", reviewer);
                        review.put("starRating", "FIVE");
                        review.put("comment", "Great facial");
                        review.put("createTime", "2026-12-20T10:00:00Z");
                        Map<String, Object> reply = new LinkedHashMap<String, Object>();
                        reply.put("comment", "Thank you!");
                        review.put("reviewReply", reply);
                        body.put("reviews", Collections.singletonList(review));
                        body.put("averageRating", 4.8);
                        body.put("totalReviewCount", 132);
                    } else if (url.contains("fetchMultiDailyMetricsTimeSeries")) {
                        List<Map<String, Object>> series = new ArrayList<Map<String, Object>>();
                        series.add(metricSeries("BUSINESS_IMPRESSIONS_MOBILE_SEARCH", "100", "50"));
                        series.add(metricSeries("WEBSITE_CLICKS", "12"));
                        series.add(metricSeries("CALL_CLICKS", "3"));
                        Map<String, Object> group = new LinkedHashMap<String, Object>();
                        group.put("dailyMetricTimeSeries", series);
                        body.put("multiDailyMetricTimeSeries", Collections.singletonList(group));
                    } else if (url.contains("searchkeywords")) {
                        List<Map<String, Object>> counts = new ArrayList<Map<String, Object>>();
                        counts.add(keyword("skin clinic jb", "value", "85"));
                        counts.add(keyword("nuvo clinic", "value", "120"));
                        counts.add(keyword("rare term", "threshold", "15"));
                        body.put("searchKeywordsCounts", counts);
                    } else if (url.contains("/accounts?")) {
                        Map<String, Object> account = new LinkedHashMap<String, Object>();
                        account.put("name", "accounts/111");
                        account.put("accountName", "Nuvo Clinic");
                        body.put("accounts", Collections.singletonList(account));
                    } else if (url.contains("/locations?")) {
                        Map<String, Object> location = new LinkedHashMap<String, Object>();
                        location.put("name", "locations/222");
                        location.put("title", "Nuvo Clinic");
                        location.put("websiteUri", "https://nuvoclinic.com.my/");
                        body.put("locations", Collections.singletonList(location));
                    }
                    return new ResponseEntity<Map>(body, HttpStatus.OK);
                });
    }

    private Map<String, Object> metricSeries(String metric, String... values) {
        List<Map<String, Object>> dated = new ArrayList<Map<String, Object>>();
        int day = 1;
        for (String value : values) {
            Map<String, Object> dv = new LinkedHashMap<String, Object>();
            dv.put("value", value);
            Map<String, Object> date = new LinkedHashMap<String, Object>();
            date.put("year", 2026);
            date.put("month", 12);
            date.put("day", day++);
            dv.put("date", date);
            dated.add(dv);
        }
        Map<String, Object> timeSeries = new LinkedHashMap<String, Object>();
        timeSeries.put("datedValues", dated);
        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("dailyMetric", metric);
        entry.put("timeSeries", timeSeries);
        return entry;
    }

    private Map<String, Object> keyword(String keyword, String kind, String amount) {
        Map<String, Object> insights = new LinkedHashMap<String, Object>();
        insights.put(kind, amount);
        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("searchKeyword", keyword);
        entry.put("insightsValue", insights);
        return entry;
    }

    @Test
    void pickLocationMatchesWebsiteThenNameElseSingleElseNull() {
        List<Map<String, Object>> locations = Arrays.asList(
                loc("Other Clinic", "https://other.com/"),
                loc("Nuvo Clinic TTDI", "https://nuvoclinic.com.my/"));
        assertEquals("Nuvo Clinic TTDI", GoogleBusinessProfileService
                .pickLocation(locations, "Nuvo Clinic", "www.nuvoclinic.com.my").get("title"));
        assertEquals("Nuvo Clinic TTDI", GoogleBusinessProfileService
                .pickLocation(locations, "Nuvo Clinic", null).get("title"));
        assertEquals("Other Clinic", GoogleBusinessProfileService.pickLocation(
                Collections.singletonList(loc("Other Clinic", null)), "X", null).get("title"));
        assertNull(GoogleBusinessProfileService.pickLocation(locations, "Unknown", "https://x.com"));
        assertNull(GoogleBusinessProfileService.pickLocation(Collections.emptyList(), "Nuvo Clinic", null));
    }

    @Test
    void notConnectedViewIsHonestEmpty() {
        Map<String, Object> view = service.view(tenant);
        assertEquals(Boolean.FALSE, view.get("connected"));
        assertTrue(((List<?>) view.get("reviews")).isEmpty());
        assertTrue(((List<?>) view.get("keywords")).isEmpty());
        assertNull(view.get("rating"));
        assertTrue(String.valueOf(view.get("scopeNote")).contains("only reads"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void syncCachesRatingReviewsPerformanceKeywords() {
        connect();
        stubGoogle();
        Map<String, Object> view = service.sync(tenant);
        assertEquals(Boolean.TRUE, view.get("connected"));
        Map<String, Object> rating = (Map<String, Object>) view.get("rating");
        assertEquals(4.8d, ((Number) rating.get("average")).doubleValue(), 0.001);
        assertEquals(132L, ((Number) rating.get("total")).longValue());
        List<Map<String, Object>> reviews = (List<Map<String, Object>>) view.get("reviews");
        assertEquals("Melvis Ho", reviews.get(0).get("author"));
        assertEquals(5, reviews.get(0).get("stars"));
        assertEquals(Boolean.TRUE, reviews.get(0).get("hasReply"));
        Map<String, Object> performance = (Map<String, Object>) view.get("performance");
        assertEquals(150L, ((Number) performance.get("impressionsTotal")).longValue());
        Map<String, Object> metrics = (Map<String, Object>) performance.get("metrics");
        assertEquals(12L, ((Number) metrics.get("WEBSITE_CLICKS")).longValue());
        List<Map<String, Object>> daily = (List<Map<String, Object>>) performance.get("dailySeries");
        assertEquals(2, daily.size());
        assertEquals("2026-12-01", daily.get(0).get("date"));
        assertEquals(100L, ((Number) daily.get(0).get("views")).longValue());
        assertEquals(3L, ((Number) daily.get(0).get("calls")).longValue());
        assertEquals(50L, ((Number) daily.get(1).get("views")).longValue());
        List<Map<String, Object>> keywords = (List<Map<String, Object>>) view.get("keywords");
        assertEquals("nuvo clinic", keywords.get(0).get("keyword"));
        assertEquals(120L, ((Number) keywords.get(0).get("impressions")).longValue());
        // Threshold-only keyword is never summed as a count.
        assertEquals(0L, ((Number) keywords.get(2).get("impressions")).longValue());
        assertEquals(15L, ((Number) keywords.get(2).get("threshold")).longValue());
        assertTrue(tenant.getGbpLastSyncAt() != null);
        assertNull(tenant.getGbpSyncError());
        assertTrue(ModelKeyCrypto.isEncrypted(tenant.getGbpRefreshToken()));
        assertFalse(view.toString().contains("refresh-token"));
        // Duplicate sync overwrites the same cache, no duplicated rows.
        Map<String, Object> again = service.sync(tenant);
        assertEquals(1, ((List<?>) again.get("reviews")).size());
        assertEquals(3, ((List<?>) again.get("keywords")).size());
    }

    @Test
    void quotaZeroShowsApprovalPendingAndKeepsOldCache() {
        connect();
        stubGoogle();
        service.sync(tenant);
        String cache = tenant.getGbpCacheJson();
        when(rest.exchange(anyString(), any(HttpMethod.class), any(HttpEntity.class), eq(Map.class)))
                .thenThrow(new HttpClientErrorException(HttpStatus.FORBIDDEN, "Forbidden",
                        "{\"error\":{\"status\":\"PERMISSION_DENIED\",\"message\":\"Quota exceeded for quota metric\"}}"
                                .getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));
        Map<String, Object> view = service.sync(tenant);
        assertEquals(Boolean.TRUE, view.get("needsApproval"));
        assertEquals(cache, tenant.getGbpCacheJson());
        assertTrue(view.get("rating") != null);
    }

    @Test
    void noAccessAndRevokedClassifyHonestly() {
        assertEquals(GoogleBusinessProfileService.NO_ACCESS_MESSAGE,
                GoogleBusinessProfileService.classify(new HttpClientErrorException(HttpStatus.FORBIDDEN)));
        assertEquals(GoogleBusinessProfileService.RECONNECT_MESSAGE,
                GoogleBusinessProfileService.classify(new HttpClientErrorException(HttpStatus.UNAUTHORIZED)));
        assertEquals(GoogleBusinessProfileService.APPROVAL_MESSAGE,
                GoogleBusinessProfileService.classify(new HttpClientErrorException(HttpStatus.TOO_MANY_REQUESTS)));
    }

    @Test
    void revokedTokenShowsReconnectAndKeepsOldCache() {
        connect();
        stubGoogle();
        service.sync(tenant);
        String cache = tenant.getGbpCacheJson();
        tenant.setGbpTokenExpiry(Instant.now().minusSeconds(10));
        when(rest.postForObject(anyString(), any(HttpEntity.class), eq(Map.class)))
                .thenThrow(new HttpClientErrorException(HttpStatus.BAD_REQUEST));
        Map<String, Object> view = service.sync(tenant);
        assertEquals(Boolean.TRUE, view.get("needsReconnect"));
        assertEquals(cache, tenant.getGbpCacheJson());
    }

    @Test
    void disconnectClearsTokensLocationAndCache() {
        connect();
        tenant.setGbpCacheJson("{}");
        service.disconnect(tenant);
        assertNull(tenant.getGbpRefreshToken());
        assertNull(tenant.getGbpLocation());
        assertNull(tenant.getGbpCacheJson());
        assertEquals(Boolean.FALSE, service.view(tenant).get("connected"));
    }

    @Test
    void viewShowsConnectedAccountAndOldConnectionStaysUnknown() {
        connect();
        assertNull(service.view(tenant).get("connectedEmail"));
        tenant.setGbpEmail("nuvoclinic.my@gmail.com");
        tenant.setGbpName("Nuvo Clinic");
        Map<String, Object> view = service.view(tenant);
        assertEquals("nuvoclinic.my@gmail.com", view.get("connectedEmail"));
        assertEquals("Nuvo Clinic", view.get("connectedName"));
        service.disconnect(tenant);
        assertNull(tenant.getGbpEmail());
        assertNull(service.view(tenant).get("connectedEmail"));
    }

    @Test
    void authUrlRequestsBusinessManagePlusIdentity() {
        String url = service.buildAuthUrl(tenant);
        assertTrue(url.contains("business.manage"));
        assertTrue(url.contains("openid+email+profile"));
        assertFalse(url.contains("youtube"));
        assertFalse(url.contains("webmasters"));
        assertTrue(url.contains("state=gbp%3A7"));
    }
}
