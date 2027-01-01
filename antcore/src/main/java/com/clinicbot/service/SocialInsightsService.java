package com.clinicbot.service;

import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.SocialPostStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.SocialPostRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.net.URLEncoder;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Facebook Page + Instagram account insights (Meta Graph API), synced into a
 * per-channel DB cache (daily + manual Refresh). Analytics and Funnel Builder
 * read the cache; page loads never call Meta.
 *
 * Metrics are fetched one by one so a deprecated/renamed metric or a missing
 * permission fails only that metric (partial state), never the whole sync,
 * and numbers are never invented: a metric Meta did not return is absent.
 * Current window = last 30 days, comparison = previous 30 days.
 *
 * Permissions: Facebook needs read_insights, Instagram needs
 * instagram_manage_insights (both requested at Facebook connect; with a
 * Login for Business config_id they must be added to that configuration).
 * Standard Access covers app-role users / Page admins; customer Pages need
 * Advanced Access via App Review.
 */
@Service
public class SocialInsightsService {

    private static final Logger log = LoggerFactory.getLogger(SocialInsightsService.class);
    private static final String GRAPH = "https://graph.facebook.com/v21.0/";
    /** IG account views/reach + is_from_ads breakdowns postdate the v21
     *  pin: at v21 Meta rejects views with "should be specified with
     *  parameter metric_type=total_value" even when it is specified.
     *  Newer-version calls fall back to GRAPH on failure. */
    private static final String[] GRAPH_NEWER_FIRST = {
            "https://graph.facebook.com/v27.0/", "https://graph.facebook.com/v26.0/",
            "https://graph.facebook.com/v25.0/", "https://graph.facebook.com/v24.0/",
            "https://graph.facebook.com/v23.0/", GRAPH};
    static final int WINDOW_DAYS = 30;

    /** key -> Graph metric name. Order = display order. */
    private static final String[][] FACEBOOK_METRICS = {
            {"views", "page_media_view"},
            {"viewers", "page_total_media_view_unique"},
            {"interactions", "page_post_engagements"},
            {"visits", "page_views_total"},
            {"videoViews", "page_video_views"},
            // Total watch time in milliseconds (UI formats d/h/m).
            {"watchTime", "page_video_view_time"},
            {"follows", "page_daily_follows"},
            {"unfollows", "page_daily_unfollows_unique"},
            {"conversations", "page_messages_new_conversations_unique"},
    };
    /** Messaging metrics, fetched isolated; absent when Meta returns none. */
    private static final String[][] FACEBOOK_MESSAGING_METRICS = {
            {"messageOrders", "page_messages_order_count"},
            {"contactsWithOrders", "page_messages_with_business_outcomes"},
            {"messagingConnections", "page_messages_total_messaging_connections"},
    };
    /** Snapshot metric (total followers per day), handled separately. */
    private static final String FACEBOOK_FOLLOWERS_METRIC = "page_follows";

    /** IG views/reach are total_value-only; see instagramViewsReach. */
    private static final String[] INSTAGRAM_VIEWS_REACH = {"views", "reach"};
    /** total_value-only metrics: fetched per window, no daily series. */
    private static final String[][] INSTAGRAM_TOTAL_METRICS = {
            {"interactions", "total_interactions"},
            {"accountsEngaged", "accounts_engaged"},
            {"profileTaps", "profile_links_taps"},
    };

    /** Recent content refreshed per channel; combined metric call first. */
    static final int MAX_POSTS_PER_SYNC = 50;

    /** Manual Refresh runs here: ~200 sequential Graph calls must never
     *  sit inside one HTTP request (proxy timeout / deploy restart kills
     *  it and the cache never updates). */
    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "social-insights-sync");
        thread.setDaemon(true);
        return thread;
    });
    private final ConcurrentHashMap<Long, SyncState> syncStates =
            new ConcurrentHashMap<Long, SyncState>();
    /** Sanitised shape of the last empty is_from_ads response (no token). */
    volatile String lastBreakdownDiagnostic = "";
    /** Working post-split parameter spelling, once one succeeds. */
    volatile String postSplitParams;
    /** Working Page total_value split base+params, once one succeeds. */
    volatile String pageSplitBase;
    volatile String pageSplitParams;
    /** Full post-split matrix already failed this sync; stop retrying. */
    volatile boolean postSplitExhausted;

    static final class SyncState {
        volatile boolean running;
        volatile String stage;
        volatile String error;
        volatile long startedAt;
        volatile long finishedAt;
    }

    private final CompanyChannelRepository channels;
    private final SocialPostRepository socialPosts;
    private final ObjectMapper mapper;
    private final RestTemplate http;

    @Autowired
    public SocialInsightsService(CompanyChannelRepository channels,
                                 SocialPostRepository socialPosts,
                                 ObjectMapper mapper) {
        this.channels = channels;
        this.socialPosts = socialPosts;
        this.mapper = mapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(8000);
        factory.setReadTimeout(15000);
        this.http = new RestTemplate(factory);
    }

    /** Test/legacy constructor: account insights only, no post repository. */
    public SocialInsightsService(CompanyChannelRepository channels, ObjectMapper mapper) {
        this(channels, null, mapper);
    }

    // ---- view -----------------------------------------------------------

    public Map<String, Object> view(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("facebook", platformView(tenant, "facebook"));
        out.put("instagram", platformView(tenant, "instagram"));
        out.put("windowDays", WINDOW_DAYS);
        SyncState state = tenant == null || tenant.getId() == null ? null
                : syncStates.get(tenant.getId());
        out.put("syncing", Boolean.valueOf(state != null && state.running));
        out.put("syncStage", state == null ? null : state.stage);
        out.put("syncError", state == null ? null : state.error);
        out.put("syncStartedAt", state == null || state.startedAt == 0 ? null
                : Instant.ofEpochMilli(state.startedAt).toString());
        out.put("syncFinishedAt", state == null || state.finishedAt == 0 ? null
                : Instant.ofEpochMilli(state.finishedAt).toString());
        out.put("note", "Meta Graph API totals for the last 30 days vs the previous 30 days. "
                + "Facebook viewers use Meta period-unique counts when Meta returns them "
                + "(labelled on the card; 28-day unique or daily-sum fallback otherwise). "
                + "Post engagements include clicks and video plays, so they differ from Meta "
                + "Business Suite content interactions (reactions/comments/shares/saves), which "
                + "Graph API does not return at Page level. Audience demographics "
                + "are follower snapshots; city/country percentages use the locations Meta returned. "
                + "Instagram story insights can only be captured while the story is live (24 hours); "
                + "captured values are kept after expiry.");
        return out;
    }

    private Map<String, Object> platformView(Tenant tenant, String platform) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        CompanyChannel row = tenant == null ? null
                : channels.findByTenantIdAndPlatform(tenant.getId(), platform).orElse(null);
        boolean connected = row != null && row.hasLogin();
        out.put("platform", platform);
        out.put("connected", connected);
        out.put("accountName", row == null ? null : row.getAccountName());
        String permission = "facebook".equals(platform) ? "read_insights" : "instagram_manage_insights";
        out.put("permissionName", permission);
        out.put("permission", permissionState(row, permission));
        out.put("status", row == null ? null : row.getInsightsStatus());
        out.put("error", row == null ? null : row.getInsightsError());
        Map<String, Object> cache = row == null ? null : readCache(row);
        out.put("historical", Boolean.valueOf(!connected && cache != null));
        out.put("lastSyncAt", cache == null ? null : cache.get("syncedAt"));
        out.put("metrics", cache == null ? Collections.emptyMap() : cache.get("metrics"));
        out.put("metricErrors", cache == null ? Collections.emptyMap() : cache.get("errors"));
        // Raw Meta diagnostics: tooltip/log detail only, never the headline.
        out.put("metricDiagnostics", cache == null || cache.get("diagnostics") == null
                ? Collections.emptyMap() : cache.get("diagnostics"));
        out.put("followersTotal", cache == null ? null : cache.get("followersTotal"));
        out.put("demographics", cache == null ? null : cache.get("demographics"));
        out.put("topPosts", cache == null || cache.get("topPosts") == null
                ? Collections.emptyList() : cache.get("topPosts"));
        out.put("postInsights", cache == null ? null : cache.get("postInsights"));
        out.put("ads", cache == null ? null : cache.get("ads"));
        if ("facebook".equals(platform) && cache != null) {
            out.put("adSuggestion", adSuggestion(cache));
        }
        return out;
    }

    static String permissionState(CompanyChannel row, String permission) {
        if (row == null || row.getGrantedScopes() == null || row.getGrantedScopes().trim().isEmpty()) {
            return "unknown";
        }
        return ("," + row.getGrantedScopes() + ",").contains("," + permission + ",")
                ? "granted" : "missing";
    }

    // ---- sync -----------------------------------------------------------

    // Not @Transactional: each channel save must commit on its own, so a
    // slow Instagram sync cannot hold back (or roll back) Facebook results.
    public Map<String, Object> sync(Tenant tenant) {
        SyncState state = tenant.getId() == null ? null : syncStates.get(tenant.getId());
        for (String platform : new String[]{"facebook", "instagram"}) {
            if (state != null) state.stage = platform;
            CompanyChannel row = channels.findByTenantIdAndPlatform(tenant.getId(), platform).orElse(null);
            if (row != null && row.hasLogin()) {
                syncChannel(row);
                channels.save(row);
            }
        }
        if (state != null) state.stage = null;
        return view(tenant);
    }

    /**
     * Start a background Refresh and return the current view immediately
     * (syncing=true). Concurrent refreshes for the same tenant dedupe to
     * the one already running; the frontend polls view() until
     * syncing=false, picking up each platform's interim cache as it lands.
     */
    public Map<String, Object> syncAsync(final Tenant tenant) {
        if (tenant == null || tenant.getId() == null) return view(tenant);
        final SyncState state = syncStates.computeIfAbsent(tenant.getId(),
                id -> new SyncState());
        synchronized (state) {
            if (state.running) return view(tenant);
            state.running = true;
            state.stage = "facebook";
            state.error = null;
            state.startedAt = System.currentTimeMillis();
            state.finishedAt = 0;
        }
        executor.submit(new Runnable() {
            public void run() {
                try {
                    sync(tenant);
                } catch (RuntimeException e) {
                    state.error = describe(e);
                    log.warn("Social insights background sync failed tenant={}", tenant.getId());
                } finally {
                    state.stage = null;
                    state.finishedAt = System.currentTimeMillis();
                    state.running = false;
                }
            }
        });
        return view(tenant);
    }

    /** Daily midnight KL (00:00, start of next day). */
    @Scheduled(cron = "0 0 0 * * *", zone = "Asia/Kuala_Lumpur")
    public void dailySync() {
        for (String platform : new String[]{"facebook", "instagram"}) {
            for (CompanyChannel row : channels.findByPlatform(platform)) {
                if (!row.hasLogin()) continue;
                try {
                    syncChannel(row);
                    channels.save(row);
                } catch (RuntimeException e) {
                    log.warn("Social insights daily sync failed platform={} tenant={}",
                            platform, row.getTenantId());
                }
            }
        }
    }

    /**
     * Pull one channel's insights into its cache + legacy counters.
     * Caller saves the row. Never throws for Meta errors.
     */
    public void syncChannel(CompanyChannel row) {
        String platform = row.getPlatform();
        if (!"facebook".equals(platform) && !"instagram".equals(platform)) return;
        String id = row.getAccountId() == null ? "" : row.getAccountId().trim();
        String token = tokenFor(row);
        if (id.isEmpty() || token.isEmpty()) {
            row.setInsightsStatus("error");
            row.setInsightsError("No login token stored. Reconnect this channel.");
            row.setSyncedAt(Instant.now());
            return;
        }
        if ("facebook".equals(platform) && id.startsWith("act_")) {
            row.setInsightsStatus("error");
            row.setInsightsError("Connected account is an ad account, not a Facebook Page — "
                    + "Page insights are unavailable. Reconnect and select the Page.");
            row.setSyncedAt(Instant.now());
            return;
        }
        postSplitExhausted = false;
        pageSplitBase = null;
        pageSplitParams = null;
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur"));
        long until = Instant.now().getEpochSecond();
        long since = until - (WINDOW_DAYS * 2L + 2L) * 24L * 3600L;
        Map<String, Object> metrics = new LinkedHashMap<String, Object>();
        Map<String, Object> errors = new LinkedHashMap<String, Object>();
        Map<String, Object> diagnostics = new LinkedHashMap<String, Object>();
        Long followersTotal = null;
        Map<String, Object> ads = null;
        Map<String, Object> oldCache = readCache(row);

        // Demographics FIRST (few calls), interim-persisted immediately,
        // so Audience lands in seconds even though metrics + per-post
        // insights below take ~200 Graph calls. IG needs followersTotal
        // for the 100-follower gate, so fetch that one call first.
        if (!"facebook".equals(platform)) {
            try {
                JsonNode account = graphGet(GRAPH + enc(id)
                        + "?fields=followers_count,username&access_token=" + enc(token));
                if (account.path("followers_count").isNumber()) {
                    followersTotal = Long.valueOf(account.path("followers_count").asLong(0));
                }
            } catch (RuntimeException e) {
                errors.put("followersTotal", describe(e));
            }
        }
        Map<String, Object> demographics = demographics(row, id, token, followersTotal, errors);
        if (!hasDemographicsData(demographics) && oldCache != null
                && oldCache.get("demographics") instanceof Map
                && hasDemographicsData((Map<String, Object>) oldCache.get("demographics"))) {
            // Keep the last good audience snapshot instead of blanking it on
            // a transient/permission failure; label it stale honestly.
            @SuppressWarnings("unchecked")
            Map<String, Object> kept = new LinkedHashMap<String, Object>(
                    (Map<String, Object>) oldCache.get("demographics"));
            kept.put("stale", Boolean.TRUE);
            kept.put("note", "Showing the last synced audience snapshot; the latest "
                    + "demographics refresh did not return data.");
            demographics = kept;
        }
        if (hasDemographicsData(demographics)) {
            // Interim: new Audience + previous metrics/topPosts preserved.
            persistInterim(row, platform, oldCache == null ? metrics : oldCache.get("metrics"),
                    errors, followersTotal, demographics, oldCache, diagnostics);
        }

        if ("facebook".equals(platform)) {
            for (String[] spec : FACEBOOK_METRICS) {
                try {
                    TreeMap<LocalDate, Long> series = dailySeries(id, token, spec[1], since, until, null);
                    metrics.put(spec[0], summarise(series, today));
                } catch (RuntimeException e) {
                    errors.put(spec[0], describe(e));
                }
            }
            // Viewers: replace daily-unique sum with period-unique when
            // Meta returns it (total_over_range exact window, else
            // days_28 rolling unique, labelled). Daily series kept for trend.
            try {
                Map<String, Object> viewers = periodUniqueViewers(id, token, today, until);
                if (viewers != null) metrics.put("viewers", viewers);
            } catch (RuntimeException e) {
                diagnostics.put("viewersPeriodUnique", describe(e));
            }
            // Messaging contacts (API-backed only): orders, contacts with
            // orders, messaging connections. Total contacts / organic-paid
            // / returning split is Business Suite internal, not Graph API.
            for (String[] spec : FACEBOOK_MESSAGING_METRICS) {
                try {
                    TreeMap<LocalDate, Long> series = dailySeries(id, token, spec[1], since, until, null);
                    if (series.isEmpty()) continue;
                    metrics.put(spec[0], "messagingConnections".equals(spec[0])
                            ? snapshotLatestSummary(series, today)
                            : summarise(series, today));
                } catch (RuntimeException e) {
                    diagnostics.put(spec[0], describe(e));
                }
            }
            // Read-only ads insights (ads_read). Suggest-only product:
            // never creates ads or spends. Isolated failure -> status note.
            ads = adsInsights(row);
            try {
                TreeMap<LocalDate, Long> snapshot =
                        dailySeries(id, token, FACEBOOK_FOLLOWERS_METRIC, since, until, null);
                if (!snapshot.isEmpty()) {
                    followersTotal = snapshot.lastEntry().getValue();
                    metrics.put("followers", snapshotSummary(snapshot, today));
                }
            } catch (RuntimeException e) {
                errors.put("followers", describe(e));
            }
            // Views organic vs ads: page_media_view with the is_from_ads
            // breakdown (Meta's replacement for page_impressions_paid).
            boolean viewsSplitMissing = false;
            try {
                Map<String, TreeMap<LocalDate, Long>> split =
                        dailyBreakdownSeries(id, token, "page_media_view", "is_from_ads", since, until);
                TreeMap<LocalDate, Long> organic = split.get("false");
                TreeMap<LocalDate, Long> adsViews = split.get("true");
                if ((organic == null || organic.isEmpty()) && (adsViews == null || adsViews.isEmpty())) {
                    viewsSplitMissing = true;
                    diagnostics.put("viewsBreakdown",
                            "Meta returned no organic/ads views breakdown (is_from_ads). "
                                    + lastBreakdownDiagnostic);
                } else {
                    if (organic != null && !organic.isEmpty()) {
                        metrics.put("viewsOrganic", summarise(organic, today));
                    }
                    if (adsViews != null && !adsViews.isEmpty()) {
                        metrics.put("viewsAds", summarise(adsViews, today));
                    }
                }
            } catch (RuntimeException e) {
                viewsSplitMissing = true;
                diagnostics.put("viewsBreakdown", describe(e));
            }
            if (viewsSplitMissing) {
                // Daily series ignored the breakdown (plain totals at every
                // version/spelling for Nuvo). total_value breakdowns cap the
                // window at 30 days, so ask per 30-day window instead of the
                // 62-day daily range before falling back to post-level sums.
                long[] totals = viewsSplitWindowTotals(id, token, until);
                if (totals != null) {
                    metrics.put("viewsOrganic", summary(totals[0], totals[2],
                            Collections.<Map<String, Object>>emptyList()));
                    metrics.put("viewsAds", summary(totals[1], totals[3],
                            Collections.<Map<String, Object>>emptyList()));
                    metrics.put("viewsBreakdownSource", "page-total");
                    diagnostics.remove("viewsBreakdown");
                    viewsSplitMissing = false;
                } else if (!diagnostics.containsKey("viewsBreakdown")) {
                    diagnostics.put("viewsBreakdown", lastBreakdownDiagnostic);
                }
            }
            if (viewsSplitMissing) {
                // Post-level fallback runs inside syncPostInsights below;
                // stash the flag where that stage can see it.
                metrics.put("viewsBreakdownPendingPosts", Boolean.TRUE);
            }
        } else {
            instagramViewsReach(id, token, today, until, metrics, errors);
            for (String[] spec : INSTAGRAM_TOTAL_METRICS) {
                try {
                    long current = totalValue(id, token, spec[1],
                            until - WINDOW_DAYS * 24L * 3600L, until);
                    long previous = totalValue(id, token, spec[1],
                            until - WINDOW_DAYS * 2L * 24L * 3600L, until - WINDOW_DAYS * 24L * 3600L);
                    metrics.put(spec[0], summary(current, previous,
                            Collections.<Map<String, Object>>emptyList()));
                } catch (RuntimeException e) {
                    errors.put(spec[0], describe(e));
                }
            }
            try {
                long[] follows = followsAndUnfollows(id, token,
                        until - WINDOW_DAYS * 24L * 3600L, until);
                long[] followsPrev = followsAndUnfollows(id, token,
                        until - WINDOW_DAYS * 2L * 24L * 3600L, until - WINDOW_DAYS * 24L * 3600L);
                metrics.put("follows", summary(follows[0], followsPrev[0],
                        Collections.<Map<String, Object>>emptyList()));
                metrics.put("unfollows", summary(follows[1], followsPrev[1],
                        Collections.<Map<String, Object>>emptyList()));
            } catch (RuntimeException e) {
                errors.put("follows", describe(e));
            }
        }
        // Second interim: fresh metrics + demographics before slow posts.
        if (hasRealMetrics(metrics) || hasDemographicsData(demographics)) {
            persistInterim(row, platform, metrics, errors, followersTotal, demographics, oldCache,
                    diagnostics);
        }
        boolean viewsSplitFromPosts = metrics.remove("viewsBreakdownPendingPosts") != null;
        Map<String, Object> postInsights;
        try {
            postInsights = syncPostInsights(row, id, token, errors, viewsSplitFromPosts);
        } catch (RuntimeException e) {
            postInsights = new LinkedHashMap<String, Object>();
            postInsights.put("status", "error");
            postInsights.put("topPosts", Collections.emptyList());
            diagnostics.put("postInsights", describe(e));
        }
        if (viewsSplitFromPosts) {
            long organicTotal = postInsights.get("viewsOrganicTotal") instanceof Number
                    ? ((Number) postInsights.get("viewsOrganicTotal")).longValue() : 0L;
            long adsTotal = postInsights.get("viewsAdsTotal") instanceof Number
                    ? ((Number) postInsights.get("viewsAdsTotal")).longValue() : 0L;
            if (organicTotal > 0 || adsTotal > 0) {
                // Labelled fallback: lifetime split of posts published in
                // the last 30 days, not the Page-level 30-day split.
                metrics.put("viewsOrganic", summary(organicTotal, 0L,
                        Collections.<Map<String, Object>>emptyList()));
                metrics.put("viewsAds", summary(adsTotal, 0L,
                        Collections.<Map<String, Object>>emptyList()));
                metrics.put("viewsBreakdownSource", "posts");
                diagnostics.remove("viewsBreakdown");
            } else {
                // Meta truly returned no split anywhere: clean honest note
                // in the UI, raw shape stays in diagnostics/tooltip + log.
                metrics.put("viewsBreakdownUnavailable", Boolean.TRUE);
                log.warn("Views organic/ads split unavailable platform={} diagnostic={}",
                        platform, diagnostics.get("viewsBreakdown"));
            }
        }
        if ("facebook".equals(platform)
                && postInsights.get("linkClicksTotal") instanceof Number) {
            // Lifetime link clicks of posts published in last 30 days
            // (post_clicks_by_type); no Page-level link-click metric exists.
            metrics.put("linkClicks", summary(
                    ((Number) postInsights.get("linkClicksTotal")).longValue(), 0L,
                    Collections.<Map<String, Object>>emptyList()));
            metrics.put("linkClicksSource", "posts");
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> topPosts = postInsights.get("topPosts") instanceof List
                ? (List<Map<String, Object>>) postInsights.get("topPosts")
                : Collections.<Map<String, Object>>emptyList();
        if (topPosts.isEmpty() && oldCache != null && oldCache.get("topPosts") instanceof List
                && diagnostics.containsKey("postInsights")) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> kept = (List<Map<String, Object>>) oldCache.get("topPosts");
            topPosts = kept;
            postInsights.put("stale", Boolean.TRUE);
            if (oldCache.get("postInsights") instanceof Map
                    && ((Map<?, ?>) oldCache.get("postInsights")).get("formats") != null) {
                postInsights.put("formats",
                        ((Map<?, ?>) oldCache.get("postInsights")).get("formats"));
            }
        }

        row.setSyncedAt(Instant.now());
        if (!hasRealMetrics(metrics)
                && !hasDemographicsData(demographics) && topPosts.isEmpty()) {
            // Keep the old cache untouched; surface the honest reason.
            String first = errors.isEmpty() ? "" : String.valueOf(errors.values().iterator().next());
            row.setInsightsStatus("error");
            row.setInsightsError(ChannelConnectService.insightsErrorMessage(
                    platform, first, row.getGrantedScopes()));
            return;
        }
        Map<String, Object> cache = new LinkedHashMap<String, Object>();
        cache.put("platform", platform);
        cache.put("accountName", row.getAccountName());
        cache.put("syncedAt", Instant.now().toString());
        cache.put("windowDays", WINDOW_DAYS);
        cache.put("metrics", metrics);
        cache.put("errors", errors);
        cache.put("diagnostics", diagnostics);
        cache.put("followersTotal", followersTotal);
        cache.put("demographics", demographics);
        cache.put("topPosts", topPosts);
        Map<String, Object> postSummary = new LinkedHashMap<String, Object>(postInsights);
        postSummary.remove("topPosts");
        cache.put("postInsights", postSummary);
        cache.put("ads", ads != null ? ads
                : oldCache == null ? null : oldCache.get("ads"));
        try {
            row.setInsightsCacheJson(mapper.writeValueAsString(cache));
        } catch (Exception e) {
            log.warn("Social insights cache write failed platform={}", platform);
        }
        row.setInsightsStatus(errors.isEmpty() ? "ok" : "partial");
        // Headline stays clean; raw Meta detail lives in cache diagnostics.
        row.setInsightsError(errors.isEmpty() ? null
                : "Some metrics could not sync (" + errors.keySet() + ").");
        row.setInsightsPeriod("last_30d");
        // Legacy counters used by Funnel Builder stage metrics.
        row.setImpressionCount(currentOf(metrics, "views"));
        row.setReachCount(currentOf(metrics, "facebook".equals(platform) ? "viewers" : "reach"));
        row.setClickCount(currentOf(metrics, "interactions"));
    }

    /** Metrics map minus internal split flags (not real data). */
    static boolean hasRealMetrics(Map<String, Object> metrics) {
        if (metrics == null) return false;
        for (String key : metrics.keySet()) {
            if (!"viewsBreakdownPendingPosts".equals(key)
                    && !"viewsBreakdownUnavailable".equals(key)) return true;
        }
        return false;
    }

    /** Write interim cache + save now; final cache overwrites it. */
    private void persistInterim(CompanyChannel row, String platform, Object metrics,
                                Map<String, Object> errors, Long followersTotal,
                                Map<String, Object> demographics,
                                Map<String, Object> oldCache,
                                Map<String, Object> diagnostics) {
        try {
            Map<String, Object> interim = new LinkedHashMap<String, Object>();
            interim.put("platform", platform);
            interim.put("accountName", row.getAccountName());
            interim.put("syncedAt", Instant.now().toString());
            interim.put("windowDays", WINDOW_DAYS);
            interim.put("metrics", metrics == null ? Collections.emptyMap() : metrics);
            interim.put("errors", errors);
            interim.put("diagnostics", diagnostics);
            interim.put("followersTotal", followersTotal != null ? followersTotal
                    : oldCache == null ? null : oldCache.get("followersTotal"));
            interim.put("demographics", demographics);
            interim.put("topPosts", oldCache == null || oldCache.get("topPosts") == null
                    ? Collections.emptyList() : oldCache.get("topPosts"));
            interim.put("postInsights", oldCache == null ? null : oldCache.get("postInsights"));
            row.setInsightsCacheJson(mapper.writeValueAsString(interim));
            row.setInsightsStatus(errors.isEmpty() ? "ok" : "partial");
            row.setSyncedAt(Instant.now());
            channels.save(row);
        } catch (Exception e) {
            log.warn("Social insights interim cache write failed platform={}", platform);
        }
    }

    private static Long currentOf(Map<String, Object> metrics, String key) {
        Object metric = metrics.get(key);
        if (metric instanceof Map) {
            Object current = ((Map<?, ?>) metric).get("current");
            if (current instanceof Number) return Long.valueOf(((Number) current).longValue());
        }
        return null;
    }

    private static String tokenFor(CompanyChannel row) {
        if ("facebook".equals(row.getPlatform())
                && row.getPageAccessToken() != null && !row.getPageAccessToken().trim().isEmpty()) {
            return row.getPageAccessToken().trim();
        }
        return row.getAccessToken() == null ? "" : row.getAccessToken().trim();
    }

    // ---- audience demographics -------------------------------------------

    private Map<String, Object> demographics(CompanyChannel row, String id, String token,
                                             Long followersTotal,
                                             Map<String, Object> errors) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("status", "unavailable");
        out.put("ageGender", Collections.emptyList());
        out.put("age", Collections.emptyList());
        out.put("gender", Collections.emptyList());
        out.put("cities", Collections.emptyList());
        out.put("countries", Collections.emptyList());
        Map<String, Object> demoErrors = new LinkedHashMap<String, Object>();
        out.put("errors", demoErrors);
        if ("facebook".equals(row.getPlatform())) {
            facebookDemographics(id, token, out, demoErrors);
        } else {
            if (followersTotal != null && followersTotal.longValue() < 100L) {
                out.put("note", "Instagram demographics need at least 100 followers; "
                        + "this account has " + followersTotal + ".");
                return out;
            }
            instagramDemographics(id, token, out, demoErrors);
        }
        for (Map.Entry<String, Object> entry : demoErrors.entrySet()) {
            errors.put(entry.getKey(), entry.getValue());
        }
        if (hasDemographicsData(out)) {
            out.put("status", demoErrors.isEmpty() ? "ok" : "partial");
        } else if (out.get("ageGenderNote") != null && demoErrors.isEmpty()) {
            out.put("status", "partial");
            out.put("note", String.valueOf(out.get("ageGenderNote")));
        } else if (!demoErrors.isEmpty()) {
            out.put("status", "error");
            out.put("note", "Meta did not return audience demographics for this account. "
                    + "Check the insights permission / Advanced Access, then Refresh.");
        }
        return out;
    }

    private void facebookDemographics(String id, String token, Map<String, Object> out,
                                      Map<String, Object> demoErrors) {
        // Meta removed Page age/gender demographics from the Graph API
        // (Nov 2025, no replacement); Business Suite still shows them.
        // No probing calls for it — honest note only. City/country work.
        out.put("ageGenderNote", "Meta no longer provides Facebook age/gender "
                + "demographics via the API (removed Nov 2025); city/country "
                + "are shown below, and Instagram age/gender is in its panel.");
        try {
            Map<String, Long> cities = lifetimeObject(id, token, "page_follows_city");
            out.put("cities", demographicRows(cities, 10, false));
        } catch (RuntimeException e) {
            demoErrors.put("demographicsCities", describe(e));
        }
        try {
            Map<String, Long> countries = lifetimeObject(id, token, "page_follows_country");
            out.put("countries", demographicRows(countries, 10, false));
        } catch (RuntimeException e) {
            demoErrors.put("demographicsCountries", describe(e));
        }
    }

    private void instagramDemographics(String id, String token, Map<String, Object> out,
                                       Map<String, Object> demoErrors) {
        String[][] specs = {
                {"age", "age"}, {"gender", "gender"},
                {"cities", "city"}, {"countries", "country"}};
        for (String[] spec : specs) {
            try {
                Map<String, Long> values = instagramDemographicBreakdown(id, token, spec[1]);
                if ("gender".equals(spec[0])) {
                    Map<String, Long> labelled = new LinkedHashMap<String, Long>();
                    for (Map.Entry<String, Long> entry : values.entrySet()) {
                        addTo(labelled, genderLabel(entry.getKey()), entry.getValue());
                    }
                    values = labelled;
                }
                out.put(spec[0], demographicRows(values, 10, "age".equals(spec[0])));
                if ("gender".equals(spec[0]) || "age".equals(spec[0])) {
                    out.put("total", Long.valueOf(sum(values)));
                }
            } catch (RuntimeException e) {
                String key = "demographics" + spec[0].substring(0, 1).toUpperCase(Locale.ROOT)
                        + spec[0].substring(1);
                demoErrors.put(key, describe(e));
            }
        }
    }

    /** Latest lifetime object value; period=lifetime first, day fallback. */
    private Map<String, Long> lifetimeObject(String id, String token, String metric) {
        RuntimeException last = null;
        for (String period : new String[]{"lifetime", "day"}) {
            try {
                String url = GRAPH + enc(id) + "/insights?metric=" + enc(metric)
                        + "&period=" + period + "&access_token=" + enc(token);
                JsonNode data = graphGet(url).path("data");
                if (data.isArray()) {
                    for (JsonNode entry : data) {
                        if (!metric.equals(entry.path("name").asText(""))) continue;
                        Map<String, Long> values = objectValues(entry);
                        if (!values.isEmpty()) return values;
                    }
                }
                last = new IllegalStateException("Meta returned no " + metric + " value");
            } catch (RuntimeException e) {
                last = e;
            }
        }
        throw last == null ? new IllegalStateException("Meta returned no demographics") : last;
    }

    private Map<String, Long> instagramDemographicBreakdown(String id, String token,
                                                            String breakdown) {
        String url = GRAPH + enc(id)
                + "/insights?metric=follower_demographics&period=lifetime"
                + "&metric_type=total_value&breakdown=" + enc(breakdown)
                + "&timeframe=this_month&access_token=" + enc(token);
        JsonNode data = graphGet(url).path("data");
        Map<String, Long> values = breakdownValues(data, "follower_demographics");
        if (values.isEmpty()) {
            throw new IllegalStateException(
                    "Meta returned no follower_demographics " + breakdown + " value");
        }
        return values;
    }

    static Map<String, Long> breakdownValues(JsonNode data, String metric) {
        Map<String, Long> out = new LinkedHashMap<String, Long>();
        if (!data.isArray()) return out;
        for (JsonNode entry : data) {
            if (!metric.equals(entry.path("name").asText(""))) continue;
            JsonNode breakdowns = entry.path("total_value").path("breakdowns");
            if (!breakdowns.isArray()) continue;
            for (JsonNode breakdown : breakdowns) {
                JsonNode results = breakdown.path("results");
                if (!results.isArray()) continue;
                for (JsonNode result : results) {
                    JsonNode dims = result.path("dimension_values");
                    String label = dims.isArray() && dims.size() > 0
                            ? dims.get(dims.size() - 1).asText("") : "";
                    if (!label.isEmpty() && result.path("value").isNumber()) {
                        addTo(out, label, Long.valueOf(result.path("value").asLong(0)));
                    }
                }
            }
        }
        return out;
    }

    static Map<String, Long> objectValues(JsonNode entry) {
        JsonNode value = entry.path("total_value").path("value");
        if (!value.isObject()) {
            JsonNode values = entry.path("values");
            if (values.isArray()) {
                for (int i = values.size() - 1; i >= 0; i--) {
                    JsonNode candidate = values.get(i).path("value");
                    if (candidate.isObject()) {
                        value = candidate;
                        break;
                    }
                }
            }
        }
        Map<String, Long> out = new LinkedHashMap<String, Long>();
        if (value.isObject()) {
            java.util.Iterator<Map.Entry<String, JsonNode>> fields = value.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if (field.getValue().isNumber()) {
                    out.put(field.getKey(), Long.valueOf(field.getValue().asLong(0)));
                }
            }
        }
        return out;
    }

    static List<Map<String, Object>> demographicRows(Map<String, Long> values, int cap,
                                                     final boolean ageOrder) {
        long total = sum(values);
        List<Map.Entry<String, Long>> entries =
                new ArrayList<Map.Entry<String, Long>>(values.entrySet());
        Collections.sort(entries, new Comparator<Map.Entry<String, Long>>() {
            public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                if (ageOrder) {
                    int rank = ageRank(a.getKey()) - ageRank(b.getKey());
                    if (rank != 0) return rank;
                }
                int byValue = Long.compare(b.getValue().longValue(), a.getValue().longValue());
                return byValue != 0 ? byValue : a.getKey().compareTo(b.getKey());
            }
        });
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, Long> entry : entries) {
            if (out.size() >= cap) break;
            out.add(demographicRow(entry.getKey(), entry.getValue(), total));
        }
        return out;
    }

    private static Map<String, Object> demographicRow(String label, Long value, long total) {
        long amount = value == null ? 0L : value.longValue();
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("label", label);
        row.put("value", Long.valueOf(amount));
        row.put("percent", total <= 0 ? null
                : Double.valueOf(Math.round(amount * 1000.0 / total) / 10.0));
        return row;
    }

    static boolean hasDemographicsData(Map<String, Object> demographics) {
        if (demographics == null) return false;
        for (String key : new String[]{"ageGender", "age", "gender", "cities", "countries"}) {
            Object value = demographics.get(key);
            if (value instanceof List && !((List<?>) value).isEmpty()) return true;
        }
        return false;
    }

    private static String genderLabel(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if ("F".equals(value) || "FEMALE".equals(value) || "WOMEN".equals(value)
                || "WOMAN".equals(value)) return "Women";
        if ("M".equals(value) || "MALE".equals(value) || "MEN".equals(value)
                || "MAN".equals(value)) return "Men";
        return "Unknown";
    }

    private static int ageRank(String age) {
        String[] order = {"13-17", "18-24", "25-34", "35-44", "45-54", "55-64", "65+"};
        for (int i = 0; i < order.length; i++) {
            if (order[i].equals(age)) return i;
        }
        return order.length;
    }

    private static long sum(Map<String, Long> values) {
        long total = 0;
        for (Long value : values.values()) {
            if (value != null) total += value.longValue();
        }
        return total;
    }

    private static void addTo(Map<String, Long> values, String key, Long amount) {
        Long current = values.get(key);
        values.put(key, Long.valueOf((current == null ? 0L : current.longValue())
                + (amount == null ? 0L : amount.longValue())));
    }

    // ---- per-post / story insights ----------------------------------------

    private Map<String, Object> syncPostInsights(CompanyChannel row, String accountId,
                                                 String token, Map<String, Object> errors,
                                                 boolean includeViewsSplit) {
        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        summary.put("status", "unavailable");
        summary.put("refreshed", Integer.valueOf(0));
        summary.put("failed", Integer.valueOf(0));
        summary.put("skippedExpiredStories", Integer.valueOf(0));
        summary.put("topPosts", Collections.emptyList());
        if (socialPosts == null || row.getTenantId() == null) {
            summary.put("note", "Post insights repository unavailable.");
            return summary;
        }
        String platform = row.getPlatform();
        if ("instagram".equals(platform)) {
            try {
                summary.put("storiesSeen", Integer.valueOf(syncInstagramStories(row, accountId, token)));
            } catch (RuntimeException e) {
                summary.put("storiesError", describe(e));
            }
        }
        SocialPlatform socialPlatform = "facebook".equals(platform)
                ? SocialPlatform.FACEBOOK : SocialPlatform.INSTAGRAM;
        Instant since = Instant.now().minusSeconds(WINDOW_DAYS * 24L * 3600L);
        List<SocialPost> recent = socialPosts
                .findByTenantIdAndPlatformAndPostedAtGreaterThanEqualOrderByPostedAtDesc(
                        row.getTenantId(), socialPlatform, since);
        List<Map<String, Object>> top = new ArrayList<Map<String, Object>>();
        int refreshed = 0;
        int failed = 0;
        int failedUnavailable = 0;
        int skippedExpired = 0;
        int considered = 0;
        String firstError = null;
        for (SocialPost post : recent) {
            if (considered >= MAX_POSTS_PER_SYNC) break;
            if (post.getExternalPostId() == null || post.getExternalPostId().trim().isEmpty()
                    || post.getExternalPostId().startsWith("mock-")) continue;
            considered++;
            if (isExpiredStory(post)) {
                skippedExpired++;
                Map<String, Object> cached = parseInsightsJson(post);
                if (cached != null) {
                    cached.put("expired", Boolean.TRUE);
                    top.add(topPostRow(post, cached));
                } else {
                    post.setInsightsError("Instagram story expired before insights were captured; "
                            + "Meta no longer returns story insights after 24 hours.");
                    socialPosts.save(post);
                }
                continue;
            }
            try {
                Map<String, Object> insights = fetchPostInsights(post, token, includeViewsSplit);
                savePostInsights(post, insights);
                refreshed++;
                top.add(topPostRow(post, insights));
            } catch (RuntimeException e) {
                // Meta simply does not provide insights for some post
                // types/ids: unavailable data, not a sync failure, so
                // it must not yellow-warn the whole card.
                if (isUnsupportedMetricError(describe(e))) {
                    failedUnavailable++;
                    post.setInsightsError(describe(e));
                    socialPosts.save(post);
                    Map<String, Object> cached = parseInsightsJson(post);
                    if (cached != null) top.add(topPostRow(post, cached));
                    continue;
                }
                failed++;
                if (firstError == null) firstError = describe(e);
                post.setInsightsError(describe(e));
                socialPosts.save(post);
                Map<String, Object> cached = parseInsightsJson(post);
                if (cached != null) top.add(topPostRow(post, cached));
            }
        }
        if (includeViewsSplit) {
            long organicTotal = 0;
            long adsTotal = 0;
            for (Map<String, Object> row2 : top) {
                organicTotal += metricValue(row2, "viewsOrganic");
                adsTotal += metricValue(row2, "viewsAds");
            }
            summary.put("viewsOrganicTotal", Long.valueOf(organicTotal));
            summary.put("viewsAdsTotal", Long.valueOf(adsTotal));
        }
        if ("facebook".equals(platform)) {
            long linkClicks = 0;
            boolean anyLinkClicks = false;
            for (Map<String, Object> row2 : top) {
                Object metricsObj = row2.get("metrics");
                if (metricsObj instanceof Map
                        && ((Map<?, ?>) metricsObj).containsKey("linkClicks")) {
                    anyLinkClicks = true;
                    linkClicks += metricValue(row2, "linkClicks");
                }
            }
            if (anyLinkClicks) summary.put("linkClicksTotal", Long.valueOf(linkClicks));
        }
        summary.put("formats", formatBreakdown(recent, top));
        Collections.sort(top, new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                int views = Long.compare(metricValue(b, "views"), metricValue(a, "views"));
                return views != 0 ? views : Long.compare(
                        metricValue(b, "interactions"), metricValue(a, "interactions"));
            }
        });
        if (top.size() > 10) top = new ArrayList<Map<String, Object>>(top.subList(0, 10));
        summary.put("considered", Integer.valueOf(considered));
        summary.put("refreshed", Integer.valueOf(refreshed));
        summary.put("failed", Integer.valueOf(failed));
        summary.put("failedUnavailable", Integer.valueOf(failedUnavailable));
        summary.put("skippedExpiredStories", Integer.valueOf(skippedExpired));
        summary.put("topPosts", top);
        if (considered == 0) {
            summary.put("status", "empty");
            summary.put("note", "No published " + platform + " posts/stories from the last 30 days "
                    + "are stored yet. Sync posts first, then Refresh insights.");
        } else if (failed == 0) {
            summary.put("status", "ok");
        } else {
            summary.put("status", refreshed > 0 || !top.isEmpty() ? "partial" : "error");
            summary.put("diagnostic", failed + " of " + considered
                    + " recent post/story insight fetch(es) failed: " + firstError);
            // A few posts Meta will not report on must not yellow-warn the
            // whole card when other posts synced fine.
            if (refreshed == 0 && top.isEmpty()) {
                errors.put("postInsights", String.valueOf(summary.get("diagnostic")));
            }
        }
        return summary;
    }

    private int syncInstagramStories(CompanyChannel row, String igId, String token) {
        // Field commas must stay literal: enc() turns them into %2C and
        // RestTemplate then re-encodes % to %252C, so Meta sees the
        // literal text id%2Ccaption and fails with a syntax error.
        String url = GRAPH + enc(igId) + "/stories?fields="
                + "id,caption,media_type,media_product_type,media_url,thumbnail_url,permalink,timestamp"
                + "&access_token=" + enc(token);
        JsonNode data = graphGet(url).path("data");
        int seen = 0;
        if (!data.isArray()) return 0;
        for (JsonNode story : data) {
            String externalId = story.path("id").asText("");
            if (externalId.isEmpty()) continue;
            seen++;
            SocialPost post = socialPosts
                    .findByTenantIdAndExternalPostId(row.getTenantId(), externalId).orElse(null);
            boolean created = post == null;
            if (created) {
                post = new SocialPost();
                post.setTenantId(row.getTenantId());
                post.setPlatform(SocialPlatform.INSTAGRAM);
                post.setExternalPostId(externalId);
            }
            post.setSource("instagram-story");
            post.setMediaType("STORY");
            String caption = story.path("caption").asText("");
            if (!caption.trim().isEmpty()) post.setCaption(caption);
            else if (created || post.getCaption() == null || post.getCaption().trim().isEmpty()) {
                post.setCaption("(Instagram story)");
            }
            String mediaUrl = story.path("thumbnail_url").asText("");
            if (mediaUrl.isEmpty()) mediaUrl = story.path("media_url").asText("");
            if (!mediaUrl.isEmpty() && mediaUrl.length() <= 2048) post.setMediaUrl(mediaUrl);
            String permalink = story.path("permalink").asText("");
            if (!permalink.isEmpty() && permalink.length() <= 2048) post.setPermalink(permalink);
            Instant when = FacebookLeadSyncService.parseTime(story.path("timestamp").asText(""));
            post.setPostedAt(when);
            if (post.getScheduledAt() == null) post.setScheduledAt(when);
            post.setStatus(SocialPostStatus.POSTED);
            socialPosts.save(post);
        }
        return seen;
    }

    /** Live/cached insights for Social Publisher post detail. Never fakes. */
    @Transactional
    public Map<String, Object> postInsights(Tenant tenant, Long postId) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("available", Boolean.FALSE);
        out.put("metrics", Collections.emptyMap());
        if (socialPosts == null || tenant == null || tenant.getId() == null || postId == null) {
            out.put("message", "Post insights are unavailable.");
            return out;
        }
        SocialPost post = socialPosts.findById(postId).orElse(null);
        if (post == null || !tenant.getId().equals(post.getTenantId())) {
            throw new IllegalArgumentException("Post not found");
        }
        out.put("postId", post.getId());
        out.put("platform", post.getPlatform() == null ? null
                : post.getPlatform().name().toLowerCase(Locale.ROOT));
        out.put("mediaType", mediaTypeOf(post));
        out.put("source", post.getSource());
        Map<String, Object> cached = parseInsightsJson(post);
        if (post.getExternalPostId() == null || post.getExternalPostId().trim().isEmpty()
                || post.getExternalPostId().startsWith("mock-")) {
            out.put("message", "This post has not been published to Meta yet, so there are no insights.");
            return out;
        }
        if (isExpiredStory(post)) {
            if (cached != null) {
                cached.put("expired", Boolean.TRUE);
                out.putAll(cached);
                out.put("available", Boolean.TRUE);
                out.put("message", "Story expired; showing insights captured while it was live.");
            } else {
                out.put("expired", Boolean.TRUE);
                out.put("message", "This Instagram story expired before insights were captured; "
                        + "Meta no longer returns story insights after 24 hours.");
            }
            return out;
        }
        String platform = post.getPlatform() == SocialPlatform.FACEBOOK ? "facebook" : "instagram";
        CompanyChannel channel = channels
                .findByTenantIdAndPlatform(tenant.getId(), platform).orElse(null);
        String token = channel == null ? "" : tokenFor(channel);
        if (token.isEmpty()) {
            if (cached != null) {
                out.putAll(cached);
                out.put("available", Boolean.TRUE);
            }
            out.put("message", "Reconnect " + platform + " to refresh post insights.");
            return out;
        }
        try {
            Map<String, Object> insights = fetchPostInsights(post, token);
            savePostInsights(post, insights);
            out.putAll(insights);
            out.put("available", Boolean.TRUE);
            return out;
        } catch (RuntimeException e) {
            post.setInsightsError(describe(e));
            socialPosts.save(post);
            if (cached != null) {
                out.putAll(cached);
                out.put("available", Boolean.TRUE);
                out.put("stale", Boolean.TRUE);
            }
            out.put("message", describe(e));
            return out;
        }
    }

    Map<String, Object> fetchPostInsights(SocialPost post, String token) {
        return fetchPostInsights(post, token, false);
    }

    Map<String, Object> fetchPostInsights(SocialPost post, String token,
                                          boolean includeViewsSplit) {
        String[][] specs = postMetricSpecs(post);
        Map<String, Object> metrics = new LinkedHashMap<String, Object>();
        Map<String, Object> metricErrors = new LinkedHashMap<String, Object>();
        java.util.List<String> unavailableMetrics = new java.util.ArrayList<String>();
        Set<String> primary = new LinkedHashSet<String>();
        for (String[] spec : specs) primary.add(spec[1]);
        try {
            Map<String, Object> values = postMetricValues(post, token, joinCsv(primary));
            applyPostMetricValues(specs, values, metrics);
        } catch (RuntimeException combined) {
            // Isolate below: one deprecated metric must not sink the rest.
        }
        for (String[] spec : specs) {
            if (metrics.containsKey(spec[0])) continue;
            String lastError = null;
            for (int i = 1; i < spec.length; i++) {
                try {
                    Map<String, Object> values = postMetricValues(post, token, spec[i]);
                    Object value = values.get(spec[i]);
                    if (value != null) {
                        metrics.put(spec[0], value);
                        lastError = null;
                        break;
                    }
                    lastError = "Meta returned no " + spec[i] + " value";
                } catch (RuntimeException e) {
                    lastError = describe(e);
                }
            }
            if (!metrics.containsKey(spec[0]) && lastError != null) {
                // Meta does not provide some metrics for some media types
                // (e.g. follows/profile_visits are FEED+STORY only, not
                // REELS): that is unavailable data, not a sync failure,
                // so it must not surface as a partial-sync warning.
                if (isUnsupportedMetricError(lastError)) unavailableMetrics.add(spec[0]);
                else metricErrors.put(spec[0], lastError);
            }
        }
        if (isStory(post) && post.getPlatform() == SocialPlatform.INSTAGRAM) {
            storyNavigation(post, token, metrics, unavailableMetrics);
        }
        derivePostMetrics(post, metrics);
        if (includeViewsSplit && post.getPlatform() == SocialPlatform.FACEBOOK) {
            try {
                long[] split = postViewsSplit(post.getExternalPostId(), token);
                if (split != null) {
                    metrics.put("viewsOrganic", Long.valueOf(split[0]));
                    metrics.put("viewsAds", Long.valueOf(split[1]));
                }
            } catch (RuntimeException ignored) {
                // Fallback only; page-level error already recorded.
            }
        }
        if (metrics.isEmpty() && metricErrors.isEmpty()
                && !unavailableMetrics.isEmpty()) {
            Map<String, Object> unavailable = new LinkedHashMap<String, Object>();
            unavailable.put("status", "unavailable");
            unavailable.put("platform", post.getPlatform() == null ? null
                    : post.getPlatform().name().toLowerCase(Locale.ROOT));
            unavailable.put("mediaType", mediaTypeOf(post));
            unavailable.put("source", post.getSource());
            unavailable.put("externalPostId", post.getExternalPostId());
            unavailable.put("metrics", metrics);
            unavailable.put("metricErrors", metricErrors);
            unavailable.put("unavailableMetrics", unavailableMetrics);
            unavailable.put("syncedAt", Instant.now().toString());
            return unavailable;
        }
        if (metrics.isEmpty()) {
            String first = metricErrors.isEmpty() ? "Meta returned no post insights"
                    : String.valueOf(metricErrors.values().iterator().next());
            throw new IllegalStateException(first);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("status", metricErrors.isEmpty() ? "ok" : "partial");
        out.put("platform", post.getPlatform() == null ? null
                : post.getPlatform().name().toLowerCase(Locale.ROOT));
        out.put("mediaType", mediaTypeOf(post));
        out.put("source", post.getSource());
        out.put("externalPostId", post.getExternalPostId());
        out.put("metrics", metrics);
        out.put("metricErrors", metricErrors);
        out.put("unavailableMetrics", unavailableMetrics);
        out.put("syncedAt", Instant.now().toString());
        if (isStory(post) && post.getPostedAt() != null) {
            out.put("expiresAt", post.getPostedAt().plusSeconds(24L * 3600L).toString());
        }
        return out;
    }

    /**
     * Story taps/exits via navigation + story_navigation_action_type
     * breakdown (TAP_FORWARD/TAP_BACK/TAP_EXIT/SWIPE_FORWARD), replacing
     * the retired taps_forward/taps_back/exits metrics. Unavailable
     * navigation is quiet: listed in unavailableMetrics, never an error.
     */
    private void storyNavigation(SocialPost post, String token,
                                 Map<String, Object> metrics,
                                 java.util.List<String> unavailableMetrics) {
        String[] paramSets = {
                "breakdown=story_navigation_action_type",
                "metric_type=total_value&breakdown=story_navigation_action_type",
                "breakdowns=story_navigation_action_type"};
        for (String base : GRAPH_NEWER_FIRST) {
            for (String params : paramSets) {
                try {
                    String url = base + enc(post.getExternalPostId())
                            + "/insights?metric=navigation&" + params
                            + "&access_token=" + enc(token);
                    JsonNode data = graphGet(url).path("data");
                    if (parseStoryNavigation(data, metrics)) return;
                } catch (RuntimeException e) {
                    // Try next spelling/version; quiet if none work.
                }
            }
        }
        unavailableMetrics.add("navigation");
    }

    static boolean parseStoryNavigation(JsonNode data, Map<String, Object> metrics) {
        if (data == null || !data.isArray()) return false;
        boolean any = false;
        for (JsonNode entry : data) {
            if (!"navigation".equals(entry.path("name").asText(""))) continue;
            JsonNode total = entry.path("total_value").path("value");
            if (total.isNumber()) {
                metrics.put("navigation", Long.valueOf(total.asLong(0)));
                any = true;
            }
            JsonNode breakdowns = entry.path("total_value").path("breakdowns");
            if (breakdowns.isArray()) {
                for (JsonNode part : breakdowns) {
                    JsonNode results = part.path("results");
                    if (!results.isArray()) continue;
                    for (JsonNode result : results) {
                        String dim = result.path("dimension_values").isArray()
                                && result.path("dimension_values").size() > 0
                                ? result.path("dimension_values").get(0).asText("") : "";
                        String key = navigationKey(dim);
                        if (key != null && result.path("value").isNumber()) {
                            metrics.put(key, Long.valueOf(result.path("value").asLong(0)));
                            any = true;
                        }
                    }
                }
            }
            JsonNode values = entry.path("values");
            if (values.isArray()) {
                for (JsonNode value : values) {
                    JsonNode amount = value.path("value");
                    if (amount.isObject()) {
                        java.util.Iterator<Map.Entry<String, JsonNode>> fields =
                                amount.fields();
                        while (fields.hasNext()) {
                            Map.Entry<String, JsonNode> field = fields.next();
                            String key = navigationKey(field.getKey());
                            if (key != null && field.getValue().isNumber()) {
                                metrics.put(key,
                                        Long.valueOf(field.getValue().asLong(0)));
                                any = true;
                            }
                        }
                    } else if (amount.isNumber() && !metrics.containsKey("navigation")) {
                        metrics.put("navigation", Long.valueOf(amount.asLong(0)));
                        any = true;
                    }
                }
            }
        }
        return any;
    }

    private static String navigationKey(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (value.contains("TAP_FORWARD") || value.equals("FORWARD")) return "tapsForward";
        if (value.contains("TAP_BACK") || value.equals("BACK")) return "tapsBack";
        if (value.contains("TAP_EXIT") || value.contains("EXIT")) return "exits";
        if (value.contains("SWIPE_FORWARD") || value.contains("NEXT")) return "swipeForward";
        return null;
    }

    private static String[][] postMetricSpecs(SocialPost post) {
        if (post.getPlatform() == SocialPlatform.FACEBOOK) {
            // Current names only: post_impressions/post_impressions_unique
            // deprecated (2025-11 / 2026-06), post_engaged_users removed
            // 2024, unique viewers is post_total_media_view_unique (not
            // post_media_view_unique). One invalid name in the combined
            // call fails the whole call (#100 valid insights metric), and
            // post_video_views is only valid on video/reel posts.
            java.util.List<String[]> specs = new ArrayList<String[]>();
            specs.add(new String[]{"views", "post_media_view"});
            specs.add(new String[]{"reach", "post_total_media_view_unique"});
            specs.add(new String[]{"clicks", "post_clicks"});
            specs.add(new String[]{"clicksByType", "post_clicks_by_type"});
            if (isFacebookVideo(post)) {
                specs.add(new String[]{"videoViews", "post_video_views"});
            }
            specs.add(new String[]{"reactions", "post_reactions_by_type_total"});
            specs.add(new String[]{"activity", "post_activity_by_action_type"});
            return specs.toArray(new String[0][]);
        }
        if (isStory(post)) {
            return new String[][]{
                    {"views", "views", "impressions"},
                    {"reach", "reach"},
                    {"interactions", "total_interactions"},
                    {"replies", "replies"},
                    // taps_forward/taps_back/exits retired 2023-12-11;
                    // storyNavigation() reads navigation breakdown instead.
                    {"follows", "follows"},
                    {"profileVisits", "profile_visits"}};
        }
        if (isReelOrVideo(post)) {
            // follows/profile_visits are FEED+STORY only in Meta's IG media
            // insights; requesting them for a Reel always errors (#100).
            return new String[][]{
                    {"views", "views", "impressions"},
                    {"reach", "reach"},
                    {"interactions", "total_interactions"},
                    {"saved", "saved"},
                    {"shares", "shares"},
                    {"likes", "likes"},
                    {"comments", "comments"}};
        }
        return new String[][]{
                {"views", "views", "impressions"},
                {"reach", "reach"},
                {"interactions", "total_interactions"},
                {"saved", "saved"},
                {"shares", "shares"},
                {"likes", "likes"},
                {"comments", "comments"},
                {"follows", "follows"},
                {"profileVisits", "profile_visits"}};
    }

    private static boolean isReelOrVideo(SocialPost post) {
        String type = post == null || post.getMediaType() == null ? ""
                : post.getMediaType().toUpperCase(Locale.ROOT);
        return type.contains("REEL") || "VIDEO".equals(type);
    }

    private static boolean isFacebookVideo(SocialPost post) {
        String type = post == null || post.getMediaType() == null ? ""
                : post.getMediaType().toUpperCase(Locale.ROOT);
        return type.contains("VIDEO") || type.contains("REEL") || type.contains("LIVE");
    }

    private static boolean isUnsupportedMetricError(String error) {
        String msg = error == null ? "" : error.toLowerCase(Locale.ROOT);
        return msg.contains("not valid for this media")
                || msg.contains("does not exist")
                || msg.contains("nonexisting field")
                || msg.contains("unsupported get request")
                || msg.contains("cannot be loaded")
                || msg.contains("no longer available")
                || msg.contains("not available for this")
                || msg.contains("not supported for this media")
                || msg.contains("is not a valid metric")
                || msg.contains("valid insights metric")
                || msg.contains("invalid metric")
                || msg.contains("deprecated")
                || msg.contains("retired")
                || msg.contains("unknown metric");
    }

    /** Lifetime [organic, ads] for one FB post via post_media_view breakdown. */
    private long[] postViewsSplit(String externalId, String token) {
        // Same variant matrix as the Page-level call: Meta has ignored
        // breakdown= on some version/period combinations and returned
        // plain totals, which parse to nothing.
        if (postSplitExhausted) return null;
        String[] paramSets = postSplitParams != null
                ? new String[]{postSplitParams}
                : new String[]{
                "period=lifetime&breakdown=is_from_ads",
                "period=lifetime&metric_type=total_value&breakdown=is_from_ads",
                "breakdown=is_from_ads",
                "period=lifetime&breakdowns=is_from_ads"};
        for (String base : GRAPH_NEWER_FIRST) {
            for (String params : paramSets) {
                try {
                    String url = base + enc(externalId)
                            + "/insights?metric=post_media_view&" + params
                            + "&access_token=" + enc(token);
                    JsonNode data = graphGet(url).path("data");
                    TreeMap<String, TreeMap<LocalDate, Long>> parsed =
                            parseBreakdownData(data, "post_media_view",
                                    LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur")));
                    if (!parsed.isEmpty()) {
                        postSplitParams = params;
                        return new long[]{sumSeries(parsed.get("false")),
                                sumSeries(parsed.get("true"))};
                    }
                    lastBreakdownDiagnostic = "post " + base.substring(base.length() - 6)
                            + " " + params + " -> " + describeDataShape(data);
                } catch (RuntimeException e) {
                    lastBreakdownDiagnostic = "post " + params + " -> " + describe(e);
                }
            }
        }
        if (postSplitParams == null) postSplitExhausted = true;
        return null;
    }

    private static long sumSeries(TreeMap<LocalDate, Long> series) {
        long total = 0;
        if (series != null) {
            for (Long value : series.values()) {
                if (value != null) total += value.longValue();
            }
        }
        return total;
    }

    private Map<String, Object> postMetricValues(SocialPost post, String token, String metricsCsv) {
        // FB post metrics are lifetime; IG media insights take no period.
        String url = GRAPH + enc(post.getExternalPostId()) + "/insights?metric=" + metricsCsv
                + (post.getPlatform() == SocialPlatform.FACEBOOK ? "&period=lifetime" : "")
                + "&access_token=" + enc(token);
        JsonNode data = graphGet(url).path("data");
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        if (!data.isArray()) return out;
        for (JsonNode entry : data) {
            String name = entry.path("name").asText("");
            if (name.isEmpty()) continue;
            Object value = insightValue(entry);
            if (value != null) out.put(name, value);
        }
        return out;
    }

    private static Object insightValue(JsonNode entry) {
        JsonNode total = entry.path("total_value").path("value");
        if (total.isNumber()) return Long.valueOf(total.asLong(0));
        if (total.isObject()) return objectValues(entry);
        JsonNode values = entry.path("values");
        if (values.isArray()) {
            for (int i = values.size() - 1; i >= 0; i--) {
                JsonNode value = values.get(i).path("value");
                if (value.isNumber()) return Long.valueOf(value.asLong(0));
                if (value.isObject()) {
                    Map<String, Long> object = new LinkedHashMap<String, Long>();
                    java.util.Iterator<Map.Entry<String, JsonNode>> fields = value.fields();
                    while (fields.hasNext()) {
                        Map.Entry<String, JsonNode> field = fields.next();
                        if (field.getValue().isNumber()) {
                            object.put(field.getKey(), Long.valueOf(field.getValue().asLong(0)));
                        }
                    }
                    if (!object.isEmpty()) return object;
                }
            }
        }
        return null;
    }

    private static void applyPostMetricValues(String[][] specs, Map<String, Object> values,
                                              Map<String, Object> metrics) {
        for (String[] spec : specs) {
            for (int i = 1; i < spec.length; i++) {
                if (values.containsKey(spec[i])) {
                    metrics.put(spec[0], values.get(spec[i]));
                    break;
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void derivePostMetrics(SocialPost post, Map<String, Object> metrics) {
        Object reactions = metrics.get("reactions");
        if (reactions instanceof Map && !metrics.containsKey("likes")) {
            metrics.put("likes", Long.valueOf(sum((Map<String, Long>) reactions)));
        }
        Object activity = metrics.get("activity");
        if (activity instanceof Map) {
            Map<String, Long> actions = (Map<String, Long>) activity;
            for (Map.Entry<String, Long> entry : actions.entrySet()) {
                String key = entry.getKey().toLowerCase(Locale.ROOT);
                if (key.contains("share") && !metrics.containsKey("shares")) {
                    metrics.put("shares", entry.getValue());
                }
                if (key.contains("comment") && !metrics.containsKey("comments")) {
                    metrics.put("comments", entry.getValue());
                }
            }
        }
        Object clicksByType = metrics.get("clicksByType");
        if (clicksByType instanceof Map && !metrics.containsKey("linkClicks")) {
            long linkClicks = 0;
            boolean anyLink = false;
            for (Map.Entry<String, Long> entry
                    : ((Map<String, Long>) clicksByType).entrySet()) {
                if (entry.getKey() != null
                        && entry.getKey().toLowerCase(Locale.ROOT).contains("link")) {
                    linkClicks += entry.getValue() == null ? 0L : entry.getValue().longValue();
                    anyLink = true;
                }
            }
            if (anyLink) metrics.put("linkClicks", Long.valueOf(linkClicks));
        }
        if (!metrics.containsKey("interactions")) {
            long total = 0;
            boolean any = false;
            for (String key : new String[]{"likes", "comments", "shares", "saved", "replies"}) {
                Object value = metrics.get(key);
                if (value instanceof Number) {
                    total += ((Number) value).longValue();
                    any = true;
                }
            }
            if (any) metrics.put("interactions", Long.valueOf(total));
        }
        if (post.getLikeCount() != null && !metrics.containsKey("likes")) {
            metrics.put("likes", Long.valueOf(post.getLikeCount().longValue()));
        }
        if (post.getCommentCount() != null && !metrics.containsKey("comments")) {
            metrics.put("comments", Long.valueOf(post.getCommentCount().longValue()));
        }
    }

    private void savePostInsights(SocialPost post, Map<String, Object> insights) {
        try {
            post.setInsightsJson(mapper.writeValueAsString(insights));
        } catch (Exception e) {
            throw new IllegalStateException("Could not cache post insights");
        }
        post.setInsightsSyncedAt(Instant.now());
        Object errors = insights.get("metricErrors");
        post.setInsightsError(errors instanceof Map && !((Map<?, ?>) errors).isEmpty()
                ? "Some post metrics could not sync: " + ((Map<?, ?>) errors).keySet()
                : null);
        socialPosts.save(post);
    }

    private Map<String, Object> parseInsightsJson(SocialPost post) {
        if (post.getInsightsJson() == null || post.getInsightsJson().trim().isEmpty()) return null;
        try {
            return mapper.readValue(post.getInsightsJson(),
                    new TypeReference<Map<String, Object>>() { });
        } catch (Exception e) {
            return null;
        }
    }

    private static Map<String, Object> topPostRow(SocialPost post, Map<String, Object> insights) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("postId", post.getId());
        row.put("externalPostId", post.getExternalPostId());
        row.put("platform", post.getPlatform() == null ? null
                : post.getPlatform().name().toLowerCase(Locale.ROOT));
        row.put("mediaType", mediaTypeOf(post));
        row.put("source", post.getSource());
        String caption = post.getCaption() == null ? "" : post.getCaption().trim();
        row.put("caption", caption.length() > 180 ? caption.substring(0, 177) + "..." : caption);
        row.put("permalink", post.getPermalink());
        row.put("mediaUrl", post.getMediaUrl());
        row.put("postedAt", post.getPostedAt() == null ? null : post.getPostedAt().toString());
        row.put("metrics", insights.get("metrics"));
        row.put("metricErrors", insights.get("metricErrors"));
        row.put("syncedAt", insights.get("syncedAt"));
        row.put("expired", insights.get("expired"));
        row.put("expiresAt", insights.get("expiresAt"));
        return row;
    }

    private static long metricValue(Map<String, Object> topPost, String key) {
        Object metrics = topPost.get("metrics");
        if (metrics instanceof Map) {
            Object value = ((Map<?, ?>) metrics).get(key);
            if (value instanceof Number) return ((Number) value).longValue();
        }
        return 0L;
    }

    private static boolean isStory(SocialPost post) {
        return post != null && ("instagram-story".equals(post.getSource())
                || "STORY".equalsIgnoreCase(post.getMediaType() == null ? "" : post.getMediaType()));
    }

    private static boolean isExpiredStory(SocialPost post) {
        return isStory(post) && post.getPostedAt() != null
                && post.getPostedAt().plusSeconds(24L * 3600L).isBefore(Instant.now());
    }

    private static String mediaTypeOf(SocialPost post) {
        if (isStory(post)) return "STORY";
        return post.getMediaType();
    }

    private static String joinCsv(Set<String> values) {
        StringBuilder out = new StringBuilder();
        for (String value : values) {
            if (out.length() > 0) out.append(',');
            out.append(value);
        }
        return out.toString();
    }

    // ---- Graph fetching ---------------------------------------------------

    /**
     * Organic/ads Page views as 30-day total_value windows (current +
     * previous). Returns [organicCur, adsCur, organicPrev, adsPrev] or
     * null when Meta returns no split in either window. total_value
     * breakdowns are capped at 30 days, unlike the daily series range.
     */
    long[] viewsSplitWindowTotals(String id, String token, long until) {
        long window = WINDOW_DAYS * 24L * 3600L;
        long[] current = windowViewsSplit(id, token, until - window, until);
        if (current == null) return null;
        long[] previous = windowViewsSplit(id, token, until - window * 2L, until - window);
        return new long[]{current[0], current[1],
                previous == null ? 0L : previous[0],
                previous == null ? 0L : previous[1]};
    }

    private long[] windowViewsSplit(String id, String token, long since, long until) {
        String[] bases = pageSplitBase != null
                ? new String[]{pageSplitBase} : GRAPH_NEWER_FIRST;
        String[] paramSets = pageSplitParams != null
                ? new String[]{pageSplitParams}
                : new String[]{
                "period=day&metric_type=total_value&breakdown=is_from_ads",
                "metric_type=total_value&breakdown=is_from_ads",
                "period=day&metric_type=total_value&breakdowns=is_from_ads"};
        for (String base : bases) {
            for (String params : paramSets) {
                try {
                    String url = base + enc(id)
                            + "/insights?metric=page_media_view&" + params
                            + "&since=" + since + "&until=" + until
                            + "&access_token=" + enc(token);
                    JsonNode data = graphGet(url).path("data");
                    TreeMap<String, TreeMap<LocalDate, Long>> parsed =
                            parseBreakdownData(data, "page_media_view",
                                    Instant.ofEpochSecond(until)
                                            .atZone(ZoneId.of("Asia/Kuala_Lumpur"))
                                            .toLocalDate());
                    long organic = sumSeries(parsed.get("false"));
                    long ads = sumSeries(parsed.get("true"));
                    if (!parsed.isEmpty() && (organic > 0 || ads > 0)) {
                        pageSplitBase = base;
                        pageSplitParams = params;
                        return new long[]{organic, ads};
                    }
                    lastBreakdownDiagnostic = "page-total "
                            + base.substring(base.length() - 6) + " " + params
                            + " -> " + describeDataShape(data);
                } catch (RuntimeException e) {
                    lastBreakdownDiagnostic = "page-total " + params
                            + " -> " + describe(e);
                }
            }
        }
        return null;
    }

    /**
     * Daily values split by a boolean breakdown (e.g. is_from_ads).
     * Meta returns this in a few shapes depending on version: values[]
     * with an object value {"true":x,"false":y}, total_value breakdowns
     * with dimension_values, or separate entries titled by dimension.
     * Parse all of them; keys normalised to "true"/"false".
     */
    TreeMap<String, TreeMap<LocalDate, Long>> dailyBreakdownSeries(
            String id, String token, String metric, String breakdown, long since, long until) {
        // The is_from_ads breakdown is a newer Insights feature; the
        // app-wide v21.0 pin can ignore the breakdown parameter and
        // return plain totals. Try newer Graph versions first, then v21,
        // and several parameter spellings: period=day alone returned
        // empty/plain data for Nuvo at v24/v23/v21, so also try
        // metric_type=total_value, no period, and the plural
        // breakdowns= spelling. First non-empty split wins; the shape
        // of the last empty response is kept as a sanitised diagnostic.
        String[] paramSets = {
                "period=day&breakdown=" + enc(breakdown),
                "period=day&metric_type=total_value&breakdown=" + enc(breakdown),
                "breakdown=" + enc(breakdown),
                "period=day&breakdowns=" + enc(breakdown)};
        RuntimeException lastError = null;
        for (String base : GRAPH_NEWER_FIRST) {
            for (String params : paramSets) {
                try {
                    String url = base + enc(id) + "/insights?metric=" + enc(metric)
                            + "&" + params + "&since=" + since + "&until=" + until
                            + "&access_token=" + enc(token);
                    JsonNode data = graphGet(url).path("data");
                    TreeMap<String, TreeMap<LocalDate, Long>> parsed = parseBreakdownData(
                            data, metric,
                            Instant.ofEpochSecond(until)
                                    .atZone(ZoneId.of("Asia/Kuala_Lumpur")).toLocalDate());
                    if (!parsed.isEmpty()) return parsed;
                    lastBreakdownDiagnostic = "page "
                            + base.substring(base.length() - 6) + " " + params
                            + " -> " + describeDataShape(data);
                } catch (RuntimeException e) {
                    lastError = e;
                    lastBreakdownDiagnostic = "page " + params + " -> " + describe(e);
                }
            }
        }
        if (lastError != null && lastBreakdownDiagnostic.contains("-> (#")) {
            throw lastError;
        }
        return new TreeMap<String, TreeMap<LocalDate, Long>>();
    }

    /**
     * Parse every breakdown shape Meta returns: values[] object values
     * {"0":x,"1":y} / {"true":x}, total_value breakdown results with
     * dimension_values, separate entries titled/named by dimension
     * (name may carry a suffix), and entry-level dimension_values.
     * Plain numeric totals with no dimension are NOT a split and are
     * dropped (that is Meta ignoring the breakdown parameter).
     */
    static TreeMap<String, TreeMap<LocalDate, Long>> parseBreakdownData(
            JsonNode data, String metric, LocalDate bucketDate) {
        TreeMap<String, TreeMap<LocalDate, Long>> out =
                new TreeMap<String, TreeMap<LocalDate, Long>>();
        if (data == null || !data.isArray()) return out;
        for (JsonNode entry : data) {
            String name = entry.path("name").asText("");
            if (!name.isEmpty() && !name.startsWith(metric)) continue;
            String entryKey = breakdownKey(entry.path("title").asText(""));
            if (entryKey == null) entryKey = breakdownKey(name.substring(
                    Math.min(name.length(), metric.length())));
            if (entryKey == null && entry.path("dimension_values").isArray()
                    && entry.path("dimension_values").size() > 0) {
                entryKey = breakdownKey(entry.path("dimension_values").get(0).asText(""));
            }
            JsonNode values = entry.path("values");
            if (values.isArray()) {
                for (JsonNode value : values) {
                    LocalDate date = parseDate(value.path("end_time").asText(""));
                    if (date == null) date = bucketDate;
                    JsonNode amount = value.path("value");
                    if (amount.isObject()) {
                        addBreakdownObject(out, amount, date);
                    } else if (amount.isNumber() && entryKey != null) {
                        addBreakdown(out, entryKey, date, amount.asLong(0));
                    }
                }
            }
            JsonNode breakdowns = entry.path("total_value").path("breakdowns");
            if (breakdowns.isArray()) {
                for (JsonNode part : breakdowns) {
                    JsonNode results = part.path("results");
                    if (!results.isArray()) continue;
                    for (JsonNode result : results) {
                        String dim = result.path("dimension_values").isArray()
                                && result.path("dimension_values").size() > 0
                                ? result.path("dimension_values").get(0).asText("") : "";
                        String key = breakdownKey(dim);
                        if (key != null && result.path("value").isNumber()) {
                            addBreakdown(out, key, bucketDate,
                                    result.path("value").asLong(0));
                        } else if (result.path("value").isObject()) {
                            addBreakdownObject(out, result.path("value"), bucketDate);
                        }
                    }
                }
            }
            JsonNode total = entry.path("total_value").path("value");
            if (total.isObject()) addBreakdownObject(out, total, bucketDate);
            else if (total.isNumber() && entryKey != null) {
                addBreakdown(out, entryKey, bucketDate, total.asLong(0));
            }
        }
        return out;
    }

    /** Sanitised response shape for diagnostics: names/types only. */
    static String describeDataShape(JsonNode data) {
        if (data == null || !data.isArray()) return "data=not-array";
        StringBuilder out = new StringBuilder("data=").append(data.size());
        for (JsonNode entry : data) {
            out.append(" [name=").append(entry.path("name").asText("?"))
                    .append(" period=").append(entry.path("period").asText("-"));
            JsonNode values = entry.path("values");
            if (values.isArray() && values.size() > 0) {
                JsonNode first = values.get(0).path("value");
                out.append(" values=").append(values.size())
                        .append(" valueType=").append(first.getNodeType());
                if (first.isObject()) {
                    out.append(" keys=");
                    java.util.Iterator<String> names = first.fieldNames();
                    while (names.hasNext()) out.append(names.next()).append(",");
                }
            }
            if (entry.path("total_value").isObject()) out.append(" total_value=yes");
            out.append("]");
            if (out.length() > 220) break;
        }
        return out.toString();
    }

    private static void addBreakdown(TreeMap<String, TreeMap<LocalDate, Long>> out,
                                     String key, LocalDate date, long amount) {
        TreeMap<LocalDate, Long> series = out.get(key);
        if (series == null) {
            series = new TreeMap<LocalDate, Long>();
            out.put(key, series);
        }
        Long existing = series.get(date);
        series.put(date, Long.valueOf((existing == null ? 0L : existing.longValue()) + amount));
    }

    /** Object value {"0":x,"1":y}, possibly nested under the dimension name. */
    private static void addBreakdownObject(TreeMap<String, TreeMap<LocalDate, Long>> out,
                                           JsonNode object, LocalDate date) {
        java.util.Iterator<Map.Entry<String, JsonNode>> fields = object.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            String key = breakdownKey(field.getKey());
            if (key != null && field.getValue().isNumber()) {
                addBreakdown(out, key, date, field.getValue().asLong(0));
            } else if (field.getValue().isObject()) {
                addBreakdownObject(out, field.getValue(), date);
            }
        }
    }

    static String breakdownKey(String raw) {
        if (raw == null) return null;
        String value = raw.trim().toLowerCase(Locale.ROOT);
        // Meta returns is_from_ads dimension values as "1" (ads) and
        // "0" (organic), not true/false — dropping those keys was why
        // the breakdown always came back empty.
        if (value.contains("not from ads") || value.contains("is_from_ads=false")
                || value.contains("is_from_ads=0") || value.equals("false")
                || value.equals("0") || value.contains("organic")
                || value.equals("non-paid") || value.equals("unpaid")) return "false";
        if (value.equals("true") || value.equals("1") || value.contains("from ads")
                || value.contains("is_from_ads=true") || value.contains("is_from_ads=1")
                || value.equals("ads") || value.equals("paid")) return "true";
        return null;
    }

    /** Content format bucket for a stored post. */
    static String formatOf(String mediaType, String source) {
        String type = (mediaType == null ? "" : mediaType).toUpperCase(Locale.ROOT);
        String src = (source == null ? "" : source).toLowerCase(Locale.ROOT);
        if (type.contains("REEL") || src.contains("reel")) return "reels";
        if (type.contains("STORY") || src.contains("story")) return "stories";
        if (type.contains("LIVE")) return "live";
        if (type.contains("VIDEO")) return "video";
        // Meta format view: Reels / Posts / Stories / Live.
        return "posts";
    }

    /**
     * Views/interactions/published by content format, from the posts
     * synced this run (views/interactions only where Meta returned
     * insights; published counts every stored post in the window).
     */
    static List<Map<String, Object>> formatBreakdown(List<SocialPost> recent,
                                                     List<Map<String, Object>> rows) {
        Map<String, long[]> totals = new LinkedHashMap<String, long[]>();
        for (SocialPost post : recent) {
            if (post.getExternalPostId() == null || post.getExternalPostId().trim().isEmpty()
                    || post.getExternalPostId().startsWith("mock-")) continue;
            String format = formatOf(mediaTypeOf(post), post.getSource());
            long[] bucket = totals.get(format);
            if (bucket == null) { bucket = new long[3]; totals.put(format, bucket); }
            bucket[2]++;
        }
        for (Map<String, Object> row : rows) {
            String format = formatOf(String.valueOf(row.get("mediaType")),
                    String.valueOf(row.get("source")));
            long[] bucket = totals.get(format);
            if (bucket == null) { bucket = new long[3]; totals.put(format, bucket); }
            bucket[0] += metricValue(row, "views");
            bucket[1] += metricValue(row, "interactions");
        }
        long totalViews = 0;
        for (long[] bucket : totals.values()) totalViews += bucket[0];
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, long[]> entry : totals.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("format", entry.getKey());
            row.put("views", Long.valueOf(entry.getValue()[0]));
            row.put("interactions", Long.valueOf(entry.getValue()[1]));
            row.put("published", Long.valueOf(entry.getValue()[2]));
            row.put("viewsSharePct", totalViews <= 0 ? null
                    : Double.valueOf(Math.round(entry.getValue()[0] * 1000.0 / totalViews) / 10.0));
            out.add(row);
        }
        Collections.sort(out, new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                int views = Long.compare(((Number) b.get("views")).longValue(),
                        ((Number) a.get("views")).longValue());
                return views != 0 ? views : Long.compare(
                        ((Number) b.get("published")).longValue(),
                        ((Number) a.get("published")).longValue());
            }
        });
        return out;
    }

    /** Daily values for one metric, keyed by the value's end_time date. */
    TreeMap<LocalDate, Long> dailySeries(String id, String token, String metric,
                                         long since, long until, String extraParams) {
        String url = GRAPH + enc(id) + "/insights?metric=" + enc(metric)
                + "&period=day&since=" + since + "&until=" + until
                + (extraParams == null ? "" : extraParams)
                + "&access_token=" + enc(token);
        JsonNode data = graphGet(url).path("data");
        TreeMap<LocalDate, Long> out = new TreeMap<LocalDate, Long>();
        if (data.isArray()) {
            for (JsonNode entry : data) {
                if (!metric.equals(entry.path("name").asText(""))) continue;
                JsonNode values = entry.path("values");
                if (!values.isArray()) continue;
                for (JsonNode value : values) {
                    LocalDate date = parseDate(value.path("end_time").asText(""));
                    if (date == null) continue;
                    long amount = value.path("value").isNumber()
                            ? value.path("value").asLong(0) : 0L;
                    Long existing = out.get(date);
                    out.put(date, Long.valueOf((existing == null ? 0L : existing.longValue()) + amount));
                }
            }
        }
        return out;
    }

    /**
     * IG views/reach: Meta rejects the default time_series type ("The
     * following metrics (views) should be specified with parameter
     * metric_type=total_value") and caps since/until windows at 30 days, so
     * the old 62-day dailySeries call could never succeed. Totals come from
     * two 30-day total_value windows (period-unique reach, matching Business
     * Suite); the daily trend from one combined views,reach total_value call
     * per day for the last 30 days. That is ~32 Graph calls, but sync is
     * cached (daily + manual Refresh), never on page load. A combined-call
     * failure or a missing metric falls back to per-metric calls so one bad
     * metric does not sink the other; failures stay in errors (partial).
     */
    private void instagramViewsReach(String id, String token, LocalDate today, long until,
                                     Map<String, Object> metrics, Map<String, Object> errors) {
        long daySeconds = 24L * 3600L;
        Map<String, Long> current = new LinkedHashMap<String, Long>();
        Map<String, Long> previous = new LinkedHashMap<String, Long>();
        Map<String, String> failures = new LinkedHashMap<String, String>();
        collectViewsReachWindow(id, token, until - WINDOW_DAYS * daySeconds, until,
                current, failures);
        collectViewsReachWindow(id, token, until - WINDOW_DAYS * 2L * daySeconds,
                until - WINDOW_DAYS * daySeconds, previous, failures);

        Map<String, TreeMap<LocalDate, Long>> series =
                new LinkedHashMap<String, TreeMap<LocalDate, Long>>();
        for (String metric : INSTAGRAM_VIEWS_REACH) {
            series.put(metric, new TreeMap<LocalDate, Long>());
        }
        ZoneId kl = ZoneId.of("Asia/Kuala_Lumpur");
        int failedDays = 0;
        String firstDayError = null;
        for (int i = WINDOW_DAYS - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            long start = date.atStartOfDay(kl).toEpochSecond();
            long end = Math.min(start + daySeconds, until);
            if (end <= start) continue;
            try {
                Map<String, Long> values = totalValues(id, token, "views,reach", start, end);
                for (String metric : INSTAGRAM_VIEWS_REACH) {
                    Long value = values.get(metric);
                    if (value != null) series.get(metric).put(date, value);
                }
            } catch (RuntimeException e) {
                failedDays++;
                if (firstDayError == null) firstDayError = describe(e);
            }
        }

        for (String metric : INSTAGRAM_VIEWS_REACH) {
            Long currentValue = current.get(metric);
            if (currentValue == null) {
                errors.put(metric, failures.containsKey(metric)
                        ? failures.get(metric) : "Meta returned no " + metric + " value");
            } else {
                Long previousValue = previous.get(metric);
                metrics.put(metric, summary(currentValue.longValue(),
                        previousValue == null ? 0L : previousValue.longValue(),
                        points(series.get(metric))));
            }
        }
        if (failedDays >= WINDOW_DAYS && firstDayError != null
                && (metrics.containsKey("views") || metrics.containsKey("reach"))) {
            errors.put("viewsTrend", "Daily trend unavailable: " + firstDayError);
        }
    }

    /** One 30-day views,reach total_value window, per-metric fallback. */
    private void collectViewsReachWindow(String id, String token, long since, long until,
                                         Map<String, Long> out, Map<String, String> failures) {
        try {
            out.putAll(totalValues(id, token, "views,reach", since, until));
        } catch (RuntimeException combined) {
            // Fall through: isolate per metric below.
        }
        for (String metric : INSTAGRAM_VIEWS_REACH) {
            if (out.containsKey(metric)) continue;
            try {
                out.put(metric, Long.valueOf(totalValue(id, token, metric, since, until)));
            } catch (RuntimeException e) {
                if (!failures.containsKey(metric)) failures.put(metric, describe(e));
            }
        }
    }

    /** total_value.value per metric name for a combined-metric call. */
    private Map<String, Long> totalValues(String id, String token, String metricsCsv,
                                          long since, long until) {
        RuntimeException lastError = null;
        for (String base : GRAPH_NEWER_FIRST) {
            try {
                Map<String, Long> out = totalValuesAt(base, id, token, metricsCsv, since, until);
                if (!out.isEmpty()) return out;
            } catch (RuntimeException e) {
                lastError = e;
            }
        }
        if (lastError != null) throw lastError;
        return new LinkedHashMap<String, Long>();
    }

    private Map<String, Long> totalValuesAt(String base, String id, String token,
                                            String metricsCsv, long since, long until) {
        String url = base + enc(id) + "/insights?metric=" + metricsCsv
                + "&period=day&metric_type=total_value&since=" + since + "&until=" + until
                + "&access_token=" + enc(token);
        JsonNode data = graphGet(url).path("data");
        Map<String, Long> out = new LinkedHashMap<String, Long>();
        if (data.isArray()) {
            for (JsonNode entry : data) {
                String name = entry.path("name").asText("");
                if (name.isEmpty()) continue;
                JsonNode total = entry.path("total_value").path("value");
                if (total.isNumber()) {
                    out.put(name, Long.valueOf(total.asLong(0)));
                    continue;
                }
                JsonNode values = entry.path("values");
                if (values.isArray()) {
                    long sum = 0;
                    for (JsonNode value : values) {
                        sum += value.path("value").isNumber() ? value.path("value").asLong(0) : 0L;
                    }
                    out.put(name, Long.valueOf(sum));
                }
            }
        }
        return out;
    }

    private static List<Map<String, Object>> points(TreeMap<LocalDate, Long> series) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map.Entry<LocalDate, Long> entry : series.entrySet()) {
            Map<String, Object> point = new LinkedHashMap<String, Object>();
            point.put("date", entry.getKey().toString());
            point.put("value", entry.getValue());
            out.add(point);
        }
        return out;
    }

    private long totalValue(String id, String token, String metric, long since, long until) {
        RuntimeException lastError = null;
        for (String base : GRAPH_NEWER_FIRST) {
            try {
                String url = base + enc(id) + "/insights?metric=" + enc(metric)
                        + "&period=day&metric_type=total_value&since=" + since + "&until=" + until
                        + "&access_token=" + enc(token);
                JsonNode data = graphGet(url).path("data");
                long total = 0;
                boolean seen = false;
                if (data.isArray()) {
                    for (JsonNode entry : data) {
                        if (!metric.equals(entry.path("name").asText(""))) continue;
                        seen = true;
                        total += entry.path("total_value").path("value").asLong(0);
                        JsonNode values = entry.path("values");
                        if (values.isArray()) {
                            for (JsonNode value : values) {
                                total += value.path("value").isNumber()
                                        ? value.path("value").asLong(0) : 0L;
                            }
                        }
                    }
                }
                if (seen) return total;
            } catch (RuntimeException e) {
                lastError = e;
            }
        }
        if (lastError != null) throw lastError;
        return 0L;
    }

    /** [follows, unfollows] from follows_and_unfollows with follow_type breakdown. */
    private long[] followsAndUnfollows(String id, String token, long since, long until) {
        String url = GRAPH + enc(id) + "/insights?metric=follows_and_unfollows"
                + "&period=day&metric_type=total_value&breakdown=follow_type"
                + "&since=" + since + "&until=" + until
                + "&access_token=" + enc(token);
        JsonNode data = graphGet(url).path("data");
        long follows = 0;
        long unfollows = 0;
        if (data.isArray()) {
            for (JsonNode entry : data) {
                JsonNode breakdowns = entry.path("total_value").path("breakdowns");
                if (!breakdowns.isArray()) continue;
                for (JsonNode breakdown : breakdowns) {
                    JsonNode results = breakdown.path("results");
                    if (!results.isArray()) continue;
                    for (JsonNode result : results) {
                        String type = result.path("dimension_values").isArray()
                                && result.path("dimension_values").size() > 0
                                ? result.path("dimension_values").get(0).asText("") : "";
                        long value = result.path("value").asLong(0);
                        if ("FOLLOWER".equalsIgnoreCase(type)) follows += value;
                        else if ("NON_FOLLOWER".equalsIgnoreCase(type)) unfollows += value;
                    }
                }
            }
        }
        return new long[]{follows, unfollows};
    }

    /** Overridable for tests. Throws RuntimeException with Meta's message. */
    protected JsonNode graphGet(String url) {
        try {
            // URI.create: the URL is already encoded; passing a String
            // makes RestTemplate treat it as a template and re-encode
            // % to %25 (double-encoding fields/tokens).
            String body = http.getForObject(URI.create(url), String.class);
            JsonNode root = mapper.readTree(body == null ? "{}" : body);
            JsonNode error = root.path("error");
            if (error.isObject() && !error.path("message").asText("").isEmpty()) {
                throw new IllegalStateException(error.path("message").asText(""));
            }
            return root;
        } catch (RestClientResponseException e) {
            throw new IllegalStateException(metaErrorMessage(e.getResponseBodyAsString(), e.getMessage()));
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e.getMessage() == null ? "Meta request failed" : e.getMessage());
        }
    }

    static String metaErrorMessage(String body, String fallback) {
        if (body != null) {
            try {
                JsonNode error = new ObjectMapper().readTree(body).path("error");
                String message = error.path("message").asText("");
                if (!message.isEmpty()) {
                    int code = error.path("code").asInt(0);
                    int subcode = error.path("error_subcode").asInt(0);
                    return code > 0 && !message.contains("(#" + code + ")")
                            ? "(#" + code + (subcode > 0 ? "/" + subcode : "") + ") " + message
                            : message;
                }
            } catch (Exception ignored) {
                // fall through to fallback
            }
        }
        return fallback == null ? "Meta request failed" : fallback;
    }

    /**
     * Read-only Meta ads summary for the connected user (ads_read).
     * No ad creation, no spend changes — display + suggestion only.
     * Creating/managing ads needs ads_management + App Review.
     */
    private Map<String, Object> adsInsights(CompanyChannel row) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        String userToken = row.getAccessToken() == null ? "" : row.getAccessToken().trim();
        String scopes = row.getGrantedScopes() == null ? "" : row.getGrantedScopes();
        out.put("permission", scopes.trim().isEmpty() ? "unknown"
                : ("," + scopes.replace(" ", "") + ",").contains(",ads_read,")
                ? "granted" : "missing");
        if (userToken.isEmpty()) {
            out.put("status", "unavailable");
            out.put("note", "Reconnect Facebook to check ad account access.");
            return out;
        }
        if ("missing".equals(out.get("permission"))) {
            out.put("status", "permission-missing");
            out.put("note", "ads_read was not granted. Reconnect Facebook granting ads_read "
                    + "to see read-only ad spend/results. Creating ads needs "
                    + "ads_management + Meta App Review.");
            return out;
        }
        try {
            JsonNode accounts = graphGet(GRAPH + "me/adaccounts?fields="
                    + "id,name,account_status,currency&limit=5&access_token="
                    + enc(userToken)).path("data");
            if (!accounts.isArray() || accounts.size() == 0) {
                out.put("status", "no-ad-account");
                out.put("note", "No ad account returned for this Facebook login.");
                return out;
            }
            JsonNode account = accounts.get(0);
            String actId = account.path("id").asText("");
            out.put("accountId", actId);
            out.put("accountName", account.path("name").asText(""));
            out.put("currency", account.path("currency").asText(""));
            out.put("accountStatus", account.path("account_status").asInt(0));
            JsonNode data = graphGet(GRAPH + enc(actId) + "/insights?fields="
                    + "spend,impressions,reach,clicks,ctr,cpc"
                    + "&date_preset=last_30d&access_token=" + enc(userToken)).path("data");
            if (data.isArray() && data.size() > 0) {
                JsonNode rowNode = data.get(0);
                out.put("spend", rowNode.path("spend").asText("0"));
                out.put("impressions", rowNode.path("impressions").asText("0"));
                out.put("reach", rowNode.path("reach").asText("0"));
                out.put("clicks", rowNode.path("clicks").asText("0"));
                out.put("ctr", rowNode.path("ctr").asText("0"));
                out.put("cpc", rowNode.path("cpc").asText("0"));
                out.put("dateStart", rowNode.path("date_start").asText(""));
                out.put("dateStop", rowNode.path("date_stop").asText(""));
            }
            out.put("status", "ok");
            out.put("note", "Read-only last 30 days. AntcoreAI does not create ads or spend; "
                    + "creating ads needs ads_management + Meta App Review approval.");
            return out;
        } catch (RuntimeException e) {
            out.put("status", "unavailable");
            out.put("note", "Meta did not return ad insights: " + describe(e));
            return out;
        }
    }

    /**
     * Deterministic ad suggestion from synced evidence: best format by
     * views, top post, audience snapshot. Suggest only, no creation/spend.
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> adSuggestion(Map<String, Object> cache) {
        if (cache == null) return null;
        String bestFormat = null;
        long bestViews = -1;
        Object postInsights = cache.get("postInsights");
        if (postInsights instanceof Map) {
            Object formats = ((Map<String, Object>) postInsights).get("formats");
            if (formats instanceof List) {
                for (Object item : (List<Object>) formats) {
                    if (!(item instanceof Map)) continue;
                    Map<String, Object> format = (Map<String, Object>) item;
                    long views = format.get("views") instanceof Number
                            ? ((Number) format.get("views")).longValue() : 0L;
                    if (views > bestViews) {
                        bestViews = views;
                        bestFormat = String.valueOf(format.get("format"));
                    }
                }
            }
        }
        String topCaption = null;
        Object topPosts = cache.get("topPosts");
        if (topPosts instanceof List && !((List<Object>) topPosts).isEmpty()
                && ((List<Object>) topPosts).get(0) instanceof Map) {
            Object caption = ((Map<String, Object>) ((List<Object>) topPosts).get(0)).get("caption");
            if (caption != null && !String.valueOf(caption).trim().isEmpty()) {
                topCaption = String.valueOf(caption).trim();
                if (topCaption.length() > 120) topCaption = topCaption.substring(0, 117) + "...";
            }
        }
        if (bestFormat == null && topCaption == null) return null;
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("format", bestFormat);
        out.put("formatViews", Long.valueOf(Math.max(0L, bestViews)));
        out.put("topPostCaption", topCaption);
        out.put("objective", "Click-to-WhatsApp / messages");
        out.put("note", "Suggestion only, based on your synced top content. "
                + "No ad is created and no money is spent without your approval in Meta Ads Manager.");
        return out;
    }

    /**
     * Period-unique Facebook viewers. Tries total_over_range for the exact
     * 30-day windows, then days_28 rolling unique (latest vs ~30 days ago),
     * labelled via "source". Null when Meta returns neither (caller keeps
     * the daily-unique sum, also labelled in the UI note).
     */
    private Map<String, Object> periodUniqueViewers(String id, String token,
                                                    LocalDate today, long until) {
        long day = 24L * 3600L;
        try {
            Long current = periodValue(id, token, "page_total_media_view_unique",
                    "total_over_range", until - WINDOW_DAYS * day, until);
            Long previous = periodValue(id, token, "page_total_media_view_unique",
                    "total_over_range", until - WINDOW_DAYS * 2L * day, until - WINDOW_DAYS * day);
            if (current != null && previous != null) {
                Map<String, Object> out = summary(current.longValue(), previous.longValue(),
                        dailyPoints(id, token, today, until));
                out.put("source", "period-unique");
                return out;
            }
        } catch (RuntimeException ignored) {
            // fall through to days_28
        }
        TreeMap<LocalDate, Long> rolling = periodSeries(id, token,
                "page_total_media_view_unique", "days_28",
                until - (WINDOW_DAYS * 2L + 2L) * day, until);
        if (rolling.isEmpty()) return null;
        Long current = rolling.lastEntry().getValue();
        Long previous = valueAtOrBefore(rolling, today.minusDays(WINDOW_DAYS));
        if (current == null || previous == null) return null;
        Map<String, Object> out = summary(current.longValue(), previous.longValue(),
                dailyPoints(id, token, today, until));
        out.put("source", "days_28");
        return out;
    }

    private List<Map<String, Object>> dailyPoints(String id, String token,
                                                  LocalDate today, long until) {
        try {
            TreeMap<LocalDate, Long> series = dailySeries(id, token,
                    "page_total_media_view_unique",
                    until - (WINDOW_DAYS + 2L) * 24L * 3600L, until, null);
            Object points = summarise(series, today).get("series");
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> list = points instanceof List
                    ? (List<Map<String, Object>>) points
                    : Collections.<Map<String, Object>>emptyList();
            return list;
        } catch (RuntimeException e) {
            return Collections.emptyList();
        }
    }

    private Long periodValue(String id, String token, String metric, String period,
                             long since, long until) {
        TreeMap<LocalDate, Long> series = periodSeries(id, token, metric, period, since, until);
        return series.isEmpty() ? null : series.lastEntry().getValue();
    }

    TreeMap<LocalDate, Long> periodSeries(String id, String token, String metric,
                                          String period, long since, long until) {
        String url = GRAPH + enc(id) + "/insights?metric=" + enc(metric)
                + "&period=" + enc(period) + "&since=" + since + "&until=" + until
                + "&access_token=" + enc(token);
        return parsePeriodSeries(graphGet(url).path("data"), metric);
    }

    static TreeMap<LocalDate, Long> parsePeriodSeries(JsonNode data, String metric) {
        TreeMap<LocalDate, Long> out = new TreeMap<LocalDate, Long>();
        if (!data.isArray()) return out;
        for (JsonNode entry : data) {
            if (!metric.equals(entry.path("name").asText(""))) continue;
            JsonNode total = entry.path("total_value").path("value");
            if (total.isNumber()) {
                out.put(LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur")),
                        Long.valueOf(total.asLong(0)));
                continue;
            }
            JsonNode values = entry.path("values");
            if (!values.isArray()) continue;
            for (JsonNode value : values) {
                if (!value.path("value").isNumber()) continue;
                LocalDate date = parseDate(value.path("end_time").asText(""));
                if (date == null) date = LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur"));
                out.put(date, Long.valueOf(value.path("value").asLong(0)));
            }
        }
        return out;
    }

    static Long valueAtOrBefore(TreeMap<LocalDate, Long> series, LocalDate date) {
        Map.Entry<LocalDate, Long> entry = series.floorEntry(date);
        return entry == null ? null : entry.getValue();
    }

    /** Snapshot-style summary: latest value vs value ~30 days ago. */
    static Map<String, Object> snapshotLatestSummary(TreeMap<LocalDate, Long> series,
                                                     LocalDate today) {
        long current = series.isEmpty() ? 0L : series.lastEntry().getValue().longValue();
        Long previous = valueAtOrBefore(series, today.minusDays(WINDOW_DAYS));
        return summary(current, previous == null ? 0L : previous.longValue(),
                Collections.<Map<String, Object>>emptyList());
    }

    // ---- summarising ------------------------------------------------------

    static Map<String, Object> summarise(TreeMap<LocalDate, Long> series, LocalDate today) {
        LocalDate currentStart = today.minusDays(WINDOW_DAYS - 1L);
        LocalDate previousStart = today.minusDays(WINDOW_DAYS * 2L - 1L);
        long current = 0;
        long previous = 0;
        List<Map<String, Object>> points = new ArrayList<Map<String, Object>>();
        for (Map.Entry<LocalDate, Long> entry : series.entrySet()) {
            LocalDate date = entry.getKey();
            long value = entry.getValue() == null ? 0L : entry.getValue().longValue();
            if (!date.isBefore(currentStart) && !date.isAfter(today.plusDays(1))) {
                current += value;
                Map<String, Object> point = new LinkedHashMap<String, Object>();
                point.put("date", date.toString());
                point.put("value", Long.valueOf(value));
                points.add(point);
            } else if (!date.isBefore(previousStart) && date.isBefore(currentStart)) {
                previous += value;
            }
        }
        return summary(current, previous, points);
    }

    /** Followers snapshot: current = latest total, change vs 30 days ago. */
    static Map<String, Object> snapshotSummary(TreeMap<LocalDate, Long> series, LocalDate today) {
        long latest = series.isEmpty() ? 0L : series.lastEntry().getValue().longValue();
        Long monthAgo = null;
        Long twoMonthsAgo = null;
        for (Map.Entry<LocalDate, Long> entry : series.entrySet()) {
            if (!entry.getKey().isAfter(today.minusDays(WINDOW_DAYS))) {
                monthAgo = entry.getValue();
            }
            if (!entry.getKey().isAfter(today.minusDays(WINDOW_DAYS * 2L))) {
                twoMonthsAgo = entry.getValue();
            }
        }
        long netCurrent = monthAgo == null ? 0L : latest - monthAgo.longValue();
        long netPrevious = monthAgo == null || twoMonthsAgo == null
                ? 0L : monthAgo.longValue() - twoMonthsAgo.longValue();
        Map<String, Object> out = summary(netCurrent, netPrevious,
                Collections.<Map<String, Object>>emptyList());
        out.put("total", Long.valueOf(latest));
        return out;
    }

    static Map<String, Object> summary(long current, long previous,
                                       List<Map<String, Object>> series) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("current", Long.valueOf(current));
        out.put("previous", Long.valueOf(previous));
        out.put("changePct", previous == 0 ? null
                : Double.valueOf(Math.round((current - previous) * 1000.0 / previous) / 10.0));
        out.put("series", series);
        return out;
    }

    // ---- helpers ------------------------------------------------------------

    private Map<String, Object> readCache(CompanyChannel row) {
        if (row.getInsightsCacheJson() == null || row.getInsightsCacheJson().trim().isEmpty()) {
            return null;
        }
        try {
            return mapper.readValue(row.getInsightsCacheJson(),
                    new TypeReference<Map<String, Object>>() { });
        } catch (Exception e) {
            return null;
        }
    }

    static LocalDate parseDate(String endTime) {
        if (endTime == null || endTime.length() < 10) return null;
        try {
            return LocalDate.parse(endTime.substring(0, 10));
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String describe(RuntimeException e) {
        String msg = e.getMessage() == null ? "" : e.getMessage();
        msg = msg.replaceAll("(?i)access_token=[^&\\s\"]+", "access_token=***").trim();
        if (msg.length() > 240) msg = msg.substring(0, 237) + "...";
        return msg.isEmpty() ? "Meta request failed" : msg;
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return "";
        }
    }
}
