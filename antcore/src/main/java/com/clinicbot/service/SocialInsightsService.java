package com.clinicbot.service;

import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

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
    static final int WINDOW_DAYS = 30;

    /** key -> Graph metric name. Order = display order. */
    private static final String[][] FACEBOOK_METRICS = {
            {"views", "page_media_view"},
            {"viewers", "page_total_media_view_unique"},
            {"interactions", "page_post_engagements"},
            {"visits", "page_views_total"},
            {"videoViews", "page_video_views"},
            {"follows", "page_daily_follows"},
            {"unfollows", "page_daily_unfollows_unique"},
            {"conversations", "page_messages_new_conversations_unique"},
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

    private final CompanyChannelRepository channels;
    private final ObjectMapper mapper;
    private final RestTemplate http;

    public SocialInsightsService(CompanyChannelRepository channels, ObjectMapper mapper) {
        this.channels = channels;
        this.mapper = mapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(8000);
        factory.setReadTimeout(15000);
        this.http = new RestTemplate(factory);
    }

    // ---- view -----------------------------------------------------------

    public Map<String, Object> view(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("facebook", platformView(tenant, "facebook"));
        out.put("instagram", platformView(tenant, "instagram"));
        out.put("windowDays", WINDOW_DAYS);
        out.put("note", "Meta Graph API daily totals for the last 30 days vs the previous 30 days. "
                + "Daily-unique metrics (viewers/reach) are summed per day, so totals can differ "
                + "slightly from Meta Business Suite period-unique counts.");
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
        out.put("followersTotal", cache == null ? null : cache.get("followersTotal"));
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

    @Transactional
    public Map<String, Object> sync(Tenant tenant) {
        for (String platform : new String[]{"facebook", "instagram"}) {
            CompanyChannel row = channels.findByTenantIdAndPlatform(tenant.getId(), platform).orElse(null);
            if (row != null && row.hasLogin()) {
                syncChannel(row);
                channels.save(row);
            }
        }
        return view(tenant);
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Kuala_Lumpur")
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
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur"));
        long until = Instant.now().getEpochSecond();
        long since = until - (WINDOW_DAYS * 2L + 2L) * 24L * 3600L;
        Map<String, Object> metrics = new LinkedHashMap<String, Object>();
        Map<String, Object> errors = new LinkedHashMap<String, Object>();
        Long followersTotal = null;

        if ("facebook".equals(platform)) {
            for (String[] spec : FACEBOOK_METRICS) {
                try {
                    TreeMap<LocalDate, Long> series = dailySeries(id, token, spec[1], since, until, null);
                    metrics.put(spec[0], summarise(series, today));
                } catch (RuntimeException e) {
                    errors.put(spec[0], describe(e));
                }
            }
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

        row.setSyncedAt(Instant.now());
        if (metrics.isEmpty()) {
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
        cache.put("followersTotal", followersTotal);
        try {
            row.setInsightsCacheJson(mapper.writeValueAsString(cache));
        } catch (Exception e) {
            log.warn("Social insights cache write failed platform={}", platform);
        }
        row.setInsightsStatus(errors.isEmpty() ? "ok" : "partial");
        row.setInsightsError(errors.isEmpty() ? null
                : "Some metrics could not sync (" + errors.keySet() + "): "
                + errors.values().iterator().next());
        row.setInsightsPeriod("last_30d");
        // Legacy counters used by Funnel Builder stage metrics.
        row.setImpressionCount(currentOf(metrics, "views"));
        row.setReachCount(currentOf(metrics, "facebook".equals(platform) ? "viewers" : "reach"));
        row.setClickCount(currentOf(metrics, "interactions"));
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

    // ---- Graph fetching ---------------------------------------------------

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
        String url = GRAPH + enc(id) + "/insights?metric=" + metricsCsv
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
        String url = GRAPH + enc(id) + "/insights?metric=" + enc(metric)
                + "&period=day&metric_type=total_value&since=" + since + "&until=" + until
                + "&access_token=" + enc(token);
        JsonNode data = graphGet(url).path("data");
        long total = 0;
        if (data.isArray()) {
            for (JsonNode entry : data) {
                if (!metric.equals(entry.path("name").asText(""))) continue;
                total += entry.path("total_value").path("value").asLong(0);
                JsonNode values = entry.path("values");
                if (values.isArray()) {
                    for (JsonNode value : values) {
                        total += value.path("value").isNumber() ? value.path("value").asLong(0) : 0L;
                    }
                }
            }
        }
        return total;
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
            String body = http.getForObject(url, String.class);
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
                if (!message.isEmpty()) return message;
            } catch (Exception ignored) {
                // fall through to fallback
            }
        }
        return fallback == null ? "Meta request failed" : fallback;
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
        msg = msg.replaceAll("(?i)access_token=[^&\\s\"]+", "access_token=<redacted>").trim();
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
