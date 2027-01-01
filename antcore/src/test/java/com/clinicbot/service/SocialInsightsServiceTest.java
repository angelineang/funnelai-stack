package com.clinicbot.service;

import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.SocialPostStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.SocialPostRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SocialInsightsServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();

    /** Fake Graph: returns daily values; one metric can be made to fail. */
    private SocialInsightsService service(CompanyChannelRepository channels,
                                          final String failMetric) {
        return service(channels, null, failMetric);
    }

    private SocialInsightsService service(CompanyChannelRepository channels,
                                          SocialPostRepository posts,
                                          final String failMetric) {
        return new SocialInsightsService(channels, posts, mapper) {
            @Override
            protected JsonNode graphGet(String url) {
                try {
                    if (failMetric != null && url.contains("metric=" + failMetric)) {
                        throw new IllegalStateException(
                                "(#100) The value must be a valid insights metric");
                    }
                    if (url.contains("fields=followers_count")) {
                        return mapper.readTree("{\"followers_count\":704,\"username\":\"nuvo_clinic\"}");
                    }
                    if (url.contains("/stories?")) {
                        // Field commas must stay literal, never %2C (double-encode bug).
                        if (!url.contains("fields=id,caption,media_type")) {
                            throw new IllegalStateException("Syntax error fields double-encoded: " + url);
                        }
                        return mapper.readTree("{\"data\":[{\"id\":\"story1\",\"caption\":\"POV story\","
                                + "\"media_type\":\"IMAGE\",\"media_product_type\":\"STORY\","
                                + "\"permalink\":\"https://instagram.example/story1\",\"timestamp\":\""
                                + Instant.now().toString() + "\"}]}");
                    }
                    if (url.contains("page_followers_gender_age") || url.contains("page_fans_gender_age")) {
                        String name = url.contains("page_followers_gender_age")
                                ? "page_followers_gender_age" : "page_fans_gender_age";
                        return mapper.readTree("{\"data\":[{\"name\":\"" + name + "\",\"values\":[{\"value\":"
                                + "{\"F.35-44\":270,\"M.35-44\":140,\"F.45-54\":130,\"M.45-54\":56,"
                                + "\"F.25-34\":67,\"M.25-34\":20,\"F.55-64\":13,\"M.55-64\":8}}]}]}");
                    }
                    if (url.contains("page_follows_city")) {
                        String name = "page_follows_city";
                        return mapper.readTree("{\"data\":[{\"name\":\"" + name + "\",\"values\":[{\"value\":"
                                + "{\"Kuala Lumpur, Malaysia\":185,\"Petaling Jaya, Selangor, Malaysia\":56}}]}]}");
                    }
                    if (url.contains("page_follows_country")) {
                        String name = "page_follows_country";
                        return mapper.readTree("{\"data\":[{\"name\":\"" + name + "\",\"values\":[{\"value\":"
                                + "{\"Malaysia\":636,\"Taiwan\":15}}]}]}");
                    }
                    if (url.contains("follower_demographics")) {
                        String[][] rows = url.contains("breakdown=age")
                                ? new String[][]{{"35-44", "410"}, {"45-54", "186"}, {"25-34", "87"}}
                                : url.contains("breakdown=gender")
                                ? new String[][]{{"F", "482"}, {"M", "222"}}
                                : url.contains("breakdown=city")
                                ? new String[][]{{"Kuala Lumpur, Malaysia", "185"}, {"Petaling Jaya, Selangor, Malaysia", "56"}}
                                : new String[][]{{"Malaysia", "636"}, {"Taiwan", "15"}};
                        StringBuilder results = new StringBuilder();
                        for (String[] row : rows) {
                            if (results.length() > 0) results.append(",");
                            results.append("{\"dimension_values\":[\"").append(row[0])
                                    .append("\"],\"value\":").append(row[1]).append("}");
                        }
                        return mapper.readTree("{\"data\":[{\"name\":\"follower_demographics\","
                                + "\"total_value\":{\"breakdowns\":[{\"results\":[" + results + "]}]}}]}");
                    }
                    if (url.contains("/fbpost1/insights")) {
                        return mapper.readTree("{\"data\":["
                                + "{\"name\":\"post_media_view\",\"values\":[{\"value\":1200}]},"
                                + "{\"name\":\"post_total_media_view_unique\",\"values\":[{\"value\":900}]},"
                                + "{\"name\":\"post_clicks\",\"values\":[{\"value\":25}]},"
                                + "{\"name\":\"post_reactions_by_type_total\",\"values\":[{\"value\":{\"like\":40,\"love\":10}}]},"
                                + "{\"name\":\"post_activity_by_action_type\",\"values\":[{\"value\":{\"share\":5,\"comment\":7}}]}]}");
                    }
                    if (url.contains("/igpost1/insights")) {
                        return mapper.readTree("{\"data\":["
                                + "{\"name\":\"views\",\"values\":[{\"value\":2000}]},"
                                + "{\"name\":\"reach\",\"values\":[{\"value\":1500}]},"
                                + "{\"name\":\"total_interactions\",\"values\":[{\"value\":180}]},"
                                + "{\"name\":\"saved\",\"values\":[{\"value\":30}]},"
                                + "{\"name\":\"shares\",\"values\":[{\"value\":12}]},"
                                + "{\"name\":\"likes\",\"values\":[{\"value\":100}]},"
                                + "{\"name\":\"comments\",\"values\":[{\"value\":9}]}]}");
                    }
                    if (url.contains("/story1/insights")) {
                        if (url.contains("metric=navigation")) {
                            if (!url.contains("story_navigation_action_type")) {
                                throw new IllegalStateException("breakdown required");
                            }
                            return mapper.readTree("{\"data\":[{\"name\":\"navigation\","
                                    + "\"total_value\":{\"value\":28,\"breakdowns\":[{\"results\":["
                                    + "{\"dimension_values\":[\"TAP_FORWARD\"],\"value\":20},"
                                    + "{\"dimension_values\":[\"TAP_BACK\"],\"value\":4},"
                                    + "{\"dimension_values\":[\"TAP_EXIT\"],\"value\":3},"
                                    + "{\"dimension_values\":[\"SWIPE_FORWARD\"],\"value\":1}]}]}}]}");
                        }
                        if (url.contains("taps_forward") || url.contains("taps_back")
                                || url.contains("metric=exits")) {
                            throw new IllegalStateException(
                                    "(#100) taps_forward is deprecated; use navigation");
                        }
                        return mapper.readTree("{\"data\":["
                                + "{\"name\":\"views\",\"values\":[{\"value\":72}]},"
                                + "{\"name\":\"reach\",\"values\":[{\"value\":70}]},"
                                + "{\"name\":\"total_interactions\",\"values\":[{\"value\":3}]},"
                                + "{\"name\":\"replies\",\"values\":[{\"value\":2}]},"
                                + "{\"name\":\"follows\",\"values\":[{\"value\":1}]},"
                                + "{\"name\":\"profile_visits\",\"values\":[{\"value\":5}]}]}");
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
                    if (url.contains("breakdown=is_from_ads")) {
                        LocalDate todayBd = LocalDate.now(java.time.ZoneId.of("Asia/Kuala_Lumpur"));
                        StringBuilder bdValues = new StringBuilder();
                        for (int i = 59; i >= 0; i--) {
                            if (bdValues.length() > 0) bdValues.append(",");
                            bdValues.append("{\"value\":{\"0\":2,\"1\":8},\"end_time\":\"")
                                    .append(todayBd.minusDays(i)).append("T08:00:00+0000\"}");
                        }
                        return mapper.readTree("{\"data\":[{\"name\":\"page_media_view\","
                                + "\"values\":[" + bdValues + "]}]}");
                    }
                    String name = "page_media_view";
                    for (String candidate : new String[]{"page_total_media_view_unique",
                            "page_post_engagements", "page_views_total", "page_video_views",
                            "page_video_view_time",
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
        // Organic/ads split from is_from_ads breakdown: 2/day organic, 8/day ads.
        assertTrue(row.getInsightsCacheJson().contains("\"viewsOrganic\":{\"current\":60"));
        assertTrue(row.getInsightsCacheJson().contains("\"viewsAds\":{\"current\":240"));
        assertTrue(row.getInsightsCacheJson().contains("\"watchTime\""));
    }

    @Test
    void partialMetricFailureKeepsOtherMetrics() {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        CompanyChannel row = channel("facebook");
        service(channels, "page_video_views").syncChannel(row);
        assertEquals("partial", row.getInsightsStatus());
        assertTrue(row.getInsightsError().contains("videoViews"));
        // Headline is clean; raw Meta detail stays in cache diagnostics.
        assertFalse(row.getInsightsError().contains("(#100)"));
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
    private SocialPost post(Long id, SocialPlatform platform, String externalId,
                            String caption, Instant postedAt) {
        SocialPost post = new SocialPost();
        post.setId(id);
        post.setTenantId(7L);
        post.setPlatform(platform);
        post.setExternalPostId(externalId);
        post.setCaption(caption);
        post.setPostedAt(postedAt);
        post.setScheduledAt(postedAt);
        post.setStatus(SocialPostStatus.POSTED);
        post.setSource(platform == SocialPlatform.FACEBOOK ? "facebook-feed" : "instagram-media");
        return post;
    }

    @Test
    @SuppressWarnings("unchecked")
    void facebookDemographicsAndPostInsightsCached() throws Exception {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        SocialPostRepository posts = mock(SocialPostRepository.class);
        SocialPost fbPost = post(11L, SocialPlatform.FACEBOOK, "fbpost1",
                "Skin booster promo", Instant.now());
        when(posts.findByTenantIdAndPlatformAndPostedAtGreaterThanEqualOrderByPostedAtDesc(
                eq(7L), eq(SocialPlatform.FACEBOOK), any(Instant.class)))
                .thenReturn(Collections.singletonList(fbPost));
        when(posts.save(any(SocialPost.class))).thenAnswer(invocation -> invocation.getArgument(0));
        CompanyChannel row = channel("facebook");
        service(channels, posts, null).syncChannel(row);
        assertEquals("ok", row.getInsightsStatus());
        Map<String, Object> cache = mapper.readValue(row.getInsightsCacheJson(), Map.class);
        Map<String, Object> demographics = (Map<String, Object>) cache.get("demographics");
        // FB age/gender removed by Meta: honest note, no probing, cities land.
        assertTrue(String.valueOf(demographics.get("ageGenderNote")).contains("no longer provides"));
        assertTrue(((List<?>) demographics.get("gender")).isEmpty());
        List<Map<String, Object>> cities = (List<Map<String, Object>>) demographics.get("cities");
        assertEquals("Kuala Lumpur, Malaysia", cities.get(0).get("label"));
        List<Map<String, Object>> topPosts = (List<Map<String, Object>>) cache.get("topPosts");
        Map<String, Object> metrics = (Map<String, Object>) topPosts.get(0).get("metrics");
        assertEquals(1200, ((Number) metrics.get("views")).intValue());
        assertEquals(50, ((Number) metrics.get("likes")).intValue());
        assertEquals(5, ((Number) metrics.get("shares")).intValue());
        assertTrue(fbPost.getInsightsJson().contains("\"views\":1200"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void instagramDemographicsStoryAndTopPostsCached() throws Exception {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        SocialPostRepository posts = mock(SocialPostRepository.class);
        SocialPost igPost = post(12L, SocialPlatform.INSTAGRAM, "igpost1",
                "Before and after", Instant.now());
        SocialPost story = post(13L, SocialPlatform.INSTAGRAM, "story1",
                "POV story", Instant.now());
        story.setSource("instagram-story");
        story.setMediaType("STORY");
        when(posts.findByTenantIdAndExternalPostId(7L, "story1")).thenReturn(Optional.of(story));
        when(posts.findByTenantIdAndPlatformAndPostedAtGreaterThanEqualOrderByPostedAtDesc(
                eq(7L), eq(SocialPlatform.INSTAGRAM), any(Instant.class)))
                .thenReturn(Arrays.asList(igPost, story));
        when(posts.save(any(SocialPost.class))).thenAnswer(invocation -> invocation.getArgument(0));
        CompanyChannel row = channel("instagram");
        service(channels, posts, null).syncChannel(row);
        assertEquals("ok", row.getInsightsStatus());
        Map<String, Object> cache = mapper.readValue(row.getInsightsCacheJson(), Map.class);
        assertEquals(704, ((Number) cache.get("followersTotal")).intValue());
        Map<String, Object> demographics = (Map<String, Object>) cache.get("demographics");
        List<Map<String, Object>> countries =
                (List<Map<String, Object>>) demographics.get("countries");
        assertEquals("Malaysia", countries.get(0).get("label"));
        List<Map<String, Object>> topPosts = (List<Map<String, Object>>) cache.get("topPosts");
        assertEquals(2, topPosts.size());
        assertEquals("igpost1", topPosts.get(0).get("externalPostId"));
        Map<String, Object> storyMetrics = (Map<String, Object>) topPosts.get(1).get("metrics");
        assertEquals(72, ((Number) storyMetrics.get("views")).intValue());
        assertEquals(2, ((Number) storyMetrics.get("replies")).intValue());
        // Navigation breakdown replaces retired taps/exits metrics.
        assertEquals(20, ((Number) storyMetrics.get("tapsForward")).intValue());
        assertEquals(4, ((Number) storyMetrics.get("tapsBack")).intValue());
        assertEquals(3, ((Number) storyMetrics.get("exits")).intValue());
        assertEquals(1, ((Number) storyMetrics.get("swipeForward")).intValue());
        Map<String, Object> storyErrors =
                (Map<String, Object>) topPosts.get(1).get("metricErrors");
        assertTrue(storyErrors == null || storyErrors.isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void expiredStoryKeepsCapturedInsightsAndDemographicsPartialIsHonest() throws Exception {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        SocialPostRepository posts = mock(SocialPostRepository.class);
        SocialPost story = post(14L, SocialPlatform.INSTAGRAM, "oldstory",
                "Old story", Instant.now().minusSeconds(2L * 24L * 3600L));
        story.setSource("instagram-story");
        story.setMediaType("STORY");
        story.setInsightsJson("{\"status\":\"ok\",\"metrics\":{\"views\":72,\"replies\":1}}");
        when(posts.findByTenantIdAndExternalPostId(7L, "story1")).thenReturn(Optional.empty());
        when(posts.findByTenantIdAndPlatformAndPostedAtGreaterThanEqualOrderByPostedAtDesc(
                eq(7L), eq(SocialPlatform.INSTAGRAM), any(Instant.class)))
                .thenReturn(Collections.singletonList(story));
        when(posts.save(any(SocialPost.class))).thenAnswer(invocation -> invocation.getArgument(0));
        CompanyChannel row = channel("instagram");
        service(channels, posts,
                "follower_demographics&period=lifetime&metric_type=total_value&breakdown=city")
                .syncChannel(row);
        assertEquals("partial", row.getInsightsStatus());
        assertTrue(row.getInsightsError().contains("demographicsCities"));
        Map<String, Object> cache = mapper.readValue(row.getInsightsCacheJson(), Map.class);
        List<Map<String, Object>> topPosts = (List<Map<String, Object>>) cache.get("topPosts");
        assertEquals(Boolean.TRUE, topPosts.get(0).get("expired"));
        Map<String, Object> metrics = (Map<String, Object>) topPosts.get(0).get("metrics");
        assertEquals(72, ((Number) metrics.get("views")).intValue());
    }

    @Test
    void syncAsyncReturnsImmediatelyAndDedupesConcurrentRefresh() throws Exception {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        CompanyChannel fb = channel("facebook");
        when(channels.findByTenantIdAndPlatform(7L, "facebook")).thenReturn(Optional.of(fb));
        when(channels.findByTenantIdAndPlatform(7L, "instagram")).thenReturn(Optional.empty());
        Tenant tenant = new Tenant();
        tenant.setId(7L);
        SocialInsightsService svc = service(channels, null);
        Map<String, Object> first = svc.syncAsync(tenant);
        assertEquals(Boolean.TRUE, first.get("syncing"));
        Map<String, Object> second = svc.syncAsync(tenant);
        assertEquals(Boolean.TRUE, second.get("syncing"));
        long deadline = System.currentTimeMillis() + 10000L;
        Map<String, Object> view = svc.view(tenant);
        while (Boolean.TRUE.equals(view.get("syncing"))
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(50L);
            view = svc.view(tenant);
        }
        assertEquals(Boolean.FALSE, view.get("syncing"));
        assertNull(view.get("syncError"));
        assertTrue(fb.getInsightsCacheJson().contains("Kuala Lumpur"));
    }

    @Test
    void formatBreakdownAggregatesViewsInteractionsPublished() {
        SocialPost reel = new SocialPost();
        reel.setExternalPostId("r1");
        reel.setMediaType("REEL");
        SocialPost story = new SocialPost();
        story.setExternalPostId("s1");
        story.setMediaType("STORY");
        java.util.Map<String, Object> reelRow = new java.util.LinkedHashMap<String, Object>();
        reelRow.put("mediaType", "REEL");
        reelRow.put("source", "facebook");
        java.util.Map<String, Object> reelMetrics = new java.util.LinkedHashMap<String, Object>();
        reelMetrics.put("views", Long.valueOf(105202L));
        reelMetrics.put("interactions", Long.valueOf(319L));
        reelRow.put("metrics", reelMetrics);
        java.util.Map<String, Object> storyRow = new java.util.LinkedHashMap<String, Object>();
        storyRow.put("mediaType", "STORY");
        storyRow.put("source", "facebook-story");
        java.util.Map<String, Object> storyMetrics = new java.util.LinkedHashMap<String, Object>();
        storyMetrics.put("views", Long.valueOf(1000L));
        storyMetrics.put("interactions", Long.valueOf(26L));
        storyRow.put("metrics", storyMetrics);
        java.util.List<java.util.Map<String, Object>> formats =
                SocialInsightsService.formatBreakdown(
                        Arrays.asList(reel, story), Arrays.asList(reelRow, storyRow));
        assertEquals(2, formats.size());
        assertEquals("reels", formats.get(0).get("format"));
        assertEquals(Long.valueOf(105202L), formats.get(0).get("views"));
        assertEquals(Long.valueOf(1L), formats.get(0).get("published"));
        assertEquals("stories", formats.get(1).get("format"));
        assertEquals("false", SocialInsightsService.breakdownKey("organic"));
        assertEquals("true", SocialInsightsService.breakdownKey("true"));
        // Meta's actual is_from_ads dimension values.
        assertEquals("false", SocialInsightsService.breakdownKey("0"));
        assertEquals("true", SocialInsightsService.breakdownKey("1"));
        assertNull(SocialInsightsService.breakdownKey("followers"));
    }
    @Test
    void periodUniqueParsingAndSnapshotLatest() throws Exception {
        JsonNode data = mapper.readTree("{\"data\":[{\"name\":\"page_total_media_view_unique\","
                + "\"period\":\"days_28\",\"values\":[{\"value\":71200,"
                + "\"end_time\":\"2026-12-02T08:00:00+0000\"},{\"value\":56023,"
                + "\"end_time\":\"2027-01-01T08:00:00+0000\"}]}]}");
        TreeMap<LocalDate, Long> rolling = SocialInsightsService.parsePeriodSeries(
                data.path("data"), "page_total_media_view_unique");
        assertEquals(Long.valueOf(56023L), rolling.lastEntry().getValue());
        assertEquals(Long.valueOf(71200L), SocialInsightsService.valueAtOrBefore(
                rolling, LocalDate.of(2026, 12, 2)));
        assertNull(SocialInsightsService.valueAtOrBefore(
                rolling, LocalDate.of(2026, 12, 1)));
        TreeMap<LocalDate, Long> connections = new TreeMap<LocalDate, Long>();
        connections.put(LocalDate.of(2026, 12, 2), Long.valueOf(600L));
        connections.put(LocalDate.of(2027, 1, 1), Long.valueOf(706L));
        Map<String, Object> summary = SocialInsightsService.snapshotLatestSummary(
                connections, LocalDate.of(2027, 1, 1));
        assertEquals(Long.valueOf(706L), summary.get("current"));
        assertEquals(Long.valueOf(600L), summary.get("previous"));
        assertEquals("live", SocialInsightsService.formatOf("LIVE", "facebook"));
        assertEquals("posts", SocialInsightsService.formatOf("PHOTO", "facebook"));
        assertEquals("reels", SocialInsightsService.formatOf("REEL", "facebook"));
    }

    @Test
    void adSuggestionPicksBestFormatAndTopPost() {
        java.util.Map<String, Object> cache = new java.util.LinkedHashMap<String, Object>();
        java.util.Map<String, Object> postInsights = new java.util.LinkedHashMap<String, Object>();
        java.util.Map<String, Object> reels = new java.util.LinkedHashMap<String, Object>();
        reels.put("format", "reels");
        reels.put("views", Long.valueOf(104366L));
        java.util.Map<String, Object> posts = new java.util.LinkedHashMap<String, Object>();
        posts.put("format", "posts");
        posts.put("views", Long.valueOf(12000L));
        postInsights.put("formats", Arrays.asList(posts, reels));
        cache.put("postInsights", postInsights);
        java.util.Map<String, Object> top = new java.util.LinkedHashMap<String, Object>();
        top.put("caption", "RM399 V-shape firming treatment");
        cache.put("topPosts", Arrays.asList(top));
        java.util.Map<String, Object> suggestion = SocialInsightsService.adSuggestion(cache);
        assertEquals("reels", suggestion.get("format"));
        assertEquals(Long.valueOf(104366L), suggestion.get("formatViews"));
        assertTrue(String.valueOf(suggestion.get("note")).contains("No ad is created"));
        assertNull(SocialInsightsService.adSuggestion(
                new java.util.LinkedHashMap<String, Object>()));
    }

    @Test
    void breakdownParserHandlesMetaShapesAndPlainTotals() throws Exception {
        LocalDate bucket = LocalDate.of(2026, 12, 31);
        // total_value breakdown results with true/false dimension values.
        JsonNode totalValue = mapper.readTree("{\"data\":[{\"name\":\"page_media_view\","
                + "\"total_value\":{\"breakdowns\":[{\"results\":["
                + "{\"dimension_values\":[\"false\"],\"value\":22719},"
                + "{\"dimension_values\":[\"true\"],\"value\":115955}]}]}}]}");
        TreeMap<String, TreeMap<LocalDate, Long>> parsed =
                SocialInsightsService.parseBreakdownData(
                        totalValue.path("data"), "page_media_view", bucket);
        assertEquals(Long.valueOf(22719L), parsed.get("false").get(bucket));
        assertEquals(Long.valueOf(115955L), parsed.get("true").get(bucket));
        // Separate entries named by dimension suffix.
        JsonNode suffixed = mapper.readTree("{\"data\":["
                + "{\"name\":\"page_media_view:is_from_ads=false\",\"values\":[{\"value\":10,\"end_time\":\"2026-12-30T08:00:00+0000\"}]},"
                + "{\"name\":\"page_media_view:is_from_ads=true\",\"values\":[{\"value\":90,\"end_time\":\"2026-12-30T08:00:00+0000\"}]}]}");
        parsed = SocialInsightsService.parseBreakdownData(
                suffixed.path("data"), "page_media_view", bucket);
        assertEquals(Long.valueOf(10L),
                parsed.get("false").get(LocalDate.of(2026, 12, 30)));
        assertEquals(Long.valueOf(90L),
                parsed.get("true").get(LocalDate.of(2026, 12, 30)));
        // Plain totals (breakdown ignored by Meta) are not a split.
        JsonNode plain = mapper.readTree("{\"data\":[{\"name\":\"page_media_view\","
                + "\"period\":\"day\",\"values\":[{\"value\":100,\"end_time\":\"2026-12-30T08:00:00+0000\"}]}]}");
        assertTrue(SocialInsightsService.parseBreakdownData(
                plain.path("data"), "page_media_view", bucket).isEmpty());
        assertTrue(SocialInsightsService.describeDataShape(plain.path("data"))
                .contains("valueType=NUMBER"));
        assertEquals("false", SocialInsightsService.breakdownKey("Not from ads"));
        assertEquals("true", SocialInsightsService.breakdownKey("is_from_ads=true"));
    }

    @Test
    void viewsSplitWindowTotalsUsesThirtyDayTotalValueWindows() {
        CompanyChannelRepository channels = mock(CompanyChannelRepository.class);
        final long until = 1800000000L;
        SocialInsightsService svc = new SocialInsightsService(channels, mapper) {
            @Override
            protected JsonNode graphGet(String url) {
                try {
                    // Daily breakdown ignored by Meta: plain totals only.
                    if (!url.contains("metric_type=total_value")) {
                        return mapper.readTree("{\"data\":[{\"name\":\"page_media_view\","
                                + "\"period\":\"day\",\"values\":[{\"value\":1000}]}]}");
                    }
                    boolean current = url.contains("since=" + (until - 30L * 24 * 3600));
                    long organic = current ? 22719L : 10000L;
                    long ads = current ? 115955L : 50000L;
                    return mapper.readTree("{\"data\":[{\"name\":\"page_media_view\","
                            + "\"total_value\":{\"breakdowns\":[{\"results\":["
                            + "{\"dimension_values\":[\"0\"],\"value\":" + organic + "},"
                            + "{\"dimension_values\":[\"1\"],\"value\":" + ads + "}]}]}}]}");
                } catch (Exception e) {
                    throw new IllegalStateException(e.getMessage());
                }
            }
        };
        long[] totals = svc.viewsSplitWindowTotals("12345", "token", until);
        assertEquals(22719L, totals[0]);
        assertEquals(115955L, totals[1]);
        assertEquals(10000L, totals[2]);
        assertEquals(50000L, totals[3]);
    }
}
