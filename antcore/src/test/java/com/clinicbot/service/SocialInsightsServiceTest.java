package com.clinicbot.service;

import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SocialInsightsServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();

    /** Fake Graph: returns daily values; one metric can be made to fail. */
    private SocialInsightsService service(CompanyChannelRepository channels,
                                          final String failMetric) {
        return new SocialInsightsService(channels, mapper) {
            @Override
            protected JsonNode graphGet(String url) {
                try {
                    if (failMetric != null && url.contains("metric=" + failMetric)) {
                        throw new IllegalStateException(
                                "(#100) The value must be a valid insights metric");
                    }
                    if (url.contains("follows_and_unfollows")) {
                        return mapper.readTree("{\"data\":[{\"name\":\"follows_and_unfollows\","
                                + "\"total_value\":{\"breakdowns\":[{\"results\":["
                                + "{\"dimension_values\":[\"FOLLOWER\"],\"value\":35},"
                                + "{\"dimension_values\":[\"NON_FOLLOWER\"],\"value\":3}]}]}}]}");
                    }
                    if (url.contains("metric=views,reach")) {
                        if (!url.contains("metric_type=total_value")) {
                            throw new IllegalStateException("(#100) The following metrics (views)"
                                    + " should be specified with parameter metric_type=total_value");
                        }
                        return mapper.readTree("{\"data\":[{\"name\":\"views\","
                                + "\"total_value\":{\"value\":100}},"
                                + "{\"name\":\"reach\",\"total_value\":{\"value\":40}}]}");
                    }
                    if (url.contains("metric_type=total_value")) {
                        String name = url.contains("metric=views") ? "views"
                                : url.contains("metric=reach") ? "reach"
                                : url.contains("total_interactions") ? "total_interactions"
                                : url.contains("accounts_engaged") ? "accounts_engaged"
                                : "profile_links_taps";
                        return mapper.readTree("{\"data\":[{\"name\":\"" + name
                                + "\",\"total_value\":{\"value\":327}}]}");
                    }
                    String name = "page_media_view";
                    for (String candidate : new String[]{"page_total_media_view_unique",
                            "page_post_engagements", "page_views_total", "page_video_views",
                            "page_daily_follows", "page_daily_unfollows_unique",
                            "page_messages_new_conversations_unique", "page_follows",
                            "views", "reach"}) {
                        if (url.contains("metric=" + candidate)) name = candidate;
                    }
                    LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kuala_Lumpur"));
                    StringBuilder values = new StringBuilder();
                    for (int i = 59; i >= 0; i--) {
                        if (values.length() > 0) values.append(",");
                        long value = "page_follows".equals(name) ? 1000L + (59 - i) : 10L;
                        values.append("{\"value\":").append(value)
                                .append(",\"end_time\":\"").append(today.minusDays(i))
                                .append("T08:00:00+0000\"}");
                    }
                    return mapper.readTree("{\"data\":[{\"name\":\"" + name
                            + "\",\"values\":[" + values + "]}]}");
                } catch (IllegalStateException e) {
                    throw e;
                } catch (Exception e) {
                    throw new IllegalStateException(e.getMessage());
                }
            }
        };
    }

    private CompanyChannel channel(String platform) {
        CompanyChannel row = new CompanyChannel();
        row.setTenantId(7L);
        row.setPlatform(platform);
        row.setAccountId("12345");
        row.setAccountName("Nuvo Clinic");
        row.setAccessToken("user-token");
        row.setPageAccessToken("page-token");
        row.setGrantedScopes("read_insights,instagram_manage_insights");
        return row;
    }

    @Test
    @SuppressWarnings("unchecked")
    void facebookSyncCachesThirtyVsPreviousThirty() {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        CompanyChannel row = channel("facebook");
        service(channels, null).syncChannel(row);
        assertEquals("ok", row.getInsightsStatus());
        assertNull(row.getInsightsError());
        assertEquals(Long.valueOf(300L), row.getImpressionCount());
        assertTrue(row.getInsightsCacheJson().contains("\"views\""));
        assertTrue(row.getInsightsCacheJson().contains("\"followersTotal\":1059"));
    }

    @Test
    void partialMetricFailureKeepsOtherMetrics() {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        CompanyChannel row = channel("facebook");
        service(channels, "page_video_views").syncChannel(row);
        assertEquals("partial", row.getInsightsStatus());
        assertTrue(row.getInsightsError().contains("videoViews"));
        assertTrue(row.getInsightsCacheJson().contains("\"views\""));
        assertFalse(row.getInsightsCacheJson().contains("\"videoViews\":{\"current\""));
    }

    @Test
    void allMetricsFailingKeepsOldCacheAndNamesPermission() {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        CompanyChannel row = channel("facebook");
        row.setGrantedScopes("pages_show_list");
        row.setInsightsCacheJson("{\"metrics\":{\"views\":{\"current\":1}}}");
        SocialInsightsService failing = new SocialInsightsService(channels, mapper) {
            @Override
            protected JsonNode graphGet(String url) {
                throw new IllegalStateException("(#10) Application does not have permission");
            }
        };
        failing.syncChannel(row);
        assertEquals("error", row.getInsightsStatus());
        assertTrue(row.getInsightsError().contains("read_insights was not granted"));
        assertEquals("{\"metrics\":{\"views\":{\"current\":1}}}", row.getInsightsCacheJson());
    }

    @Test
    @SuppressWarnings("unchecked")
    void instagramSyncIncludesTotalValueAndFollowsBreakdown() throws Exception {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        CompanyChannel row = channel("instagram");
        service(channels, null).syncChannel(row);
        assertEquals("ok", row.getInsightsStatus());
        Map<String, Object> cache = mapper.readValue(row.getInsightsCacheJson(), Map.class);
        Map<String, Object> metrics = (Map<String, Object>) cache.get("metrics");
        Map<String, Object> follows = (Map<String, Object>) metrics.get("follows");
        assertEquals(35, ((Number) follows.get("current")).intValue());
        Map<String, Object> interactions = (Map<String, Object>) metrics.get("interactions");
        assertEquals(327, ((Number) interactions.get("current")).intValue());
        // views/reach come from total_value windows; trend has 30 daily points.
        Map<String, Object> views = (Map<String, Object>) metrics.get("views");
        assertEquals(100, ((Number) views.get("current")).intValue());
        assertEquals(30, ((java.util.List<?>) views.get("series")).size());
        Map<String, Object> reach = (Map<String, Object>) metrics.get("reach");
        assertEquals(40, ((Number) reach.get("current")).intValue());
        assertEquals(30, ((java.util.List<?>) reach.get("series")).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void instagramViewsFailureKeepsReachAndOtherMetrics() throws Exception {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        CompanyChannel row = channel("instagram");
        service(channels, "views").syncChannel(row);
        assertEquals("partial", row.getInsightsStatus());
        assertTrue(row.getInsightsError().contains("views"));
        Map<String, Object> cache = mapper.readValue(row.getInsightsCacheJson(), Map.class);
        Map<String, Object> metrics = (Map<String, Object>) cache.get("metrics");
        assertFalse(metrics.containsKey("views"));
        Map<String, Object> reach = (Map<String, Object>) metrics.get("reach");
        assertEquals(327, ((Number) reach.get("current")).intValue());
        assertTrue(metrics.containsKey("interactions"));
    }

    @Test
    void viewShowsPermissionAndHistoricalStates() {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        CompanyChannel fb = channel("facebook");
        fb.setAccessToken(null);
        fb.setPageAccessToken(null);
        fb.setInsightsCacheJson("{\"syncedAt\":\"2026-12-30T00:00:00Z\",\"metrics\":{},\"errors\":{}}");
        when(channels.findByTenantIdAndPlatform(7L, "facebook")).thenReturn(Optional.of(fb));
        when(channels.findByTenantIdAndPlatform(7L, "instagram")).thenReturn(Optional.empty());
        Tenant tenant = new Tenant();
        tenant.setId(7L);
        Map<String, Object> view = service(channels, null).view(tenant);
        Map<?, ?> facebook = (Map<?, ?>) view.get("facebook");
        assertEquals(Boolean.FALSE, facebook.get("connected"));
        assertEquals(Boolean.TRUE, facebook.get("historical"));
        assertEquals("granted", facebook.get("permission"));
        Map<?, ?> instagram = (Map<?, ?>) view.get("instagram");
        assertEquals("unknown", instagram.get("permission"));
    }

    @Test
    void summariseComputesChangePctAndHandlesZeroPrevious() {
        LocalDate today = LocalDate.of(2026, 12, 31);
        TreeMap<LocalDate, Long> series = new TreeMap<LocalDate, Long>();
        series.put(today.minusDays(40), 100L);
        series.put(today.minusDays(5), 150L);
        Map<String, Object> summary = SocialInsightsService.summarise(series, today);
        assertEquals(150L, summary.get("current"));
        assertEquals(100L, summary.get("previous"));
        assertEquals(50.0d, summary.get("changePct"));

        TreeMap<LocalDate, Long> noPrevious = new TreeMap<LocalDate, Long>();
        noPrevious.put(today, 10L);
        assertNull(SocialInsightsService.summarise(noPrevious, today).get("changePct"));
    }
}
