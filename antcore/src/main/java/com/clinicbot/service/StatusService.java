package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.StatusCheckRecord;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.StatusIncident;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.StatusCheckRecordRepository;
import com.clinicbot.repository.StatusIncidentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.net.HttpURLConnection;
import java.net.URL;
import java.sql.Connection;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Public component health: API, database, Redis, Meta (Graph) and Stripe.
 * Probes are real (DB connection, Redis PING, unauthenticated HTTPS reachability
 * for Meta/Stripe) and cached for 60s so the public page cannot hammer anyone.
 * Uptime % comes only from recorded probe rows — with no history it reports
 * null ("collecting"), never a made-up 100%.
 */
@Service
public class StatusService {

    private static final Logger log = LoggerFactory.getLogger(StatusService.class);
    public static final List<String> COMPONENTS = Arrays.asList("api", "database", "redis", "meta", "stripe");
    private static final long CACHE_MS = 60000L;
    private static final ZoneId MYT = ZoneId.of("Asia/Kuala_Lumpur");

    private final DataSource dataSource;
    private final StringRedisTemplate redis;
    private final AppProperties appProperties;
    private final StatusCheckRecordRepository checkRepository;
    private final StatusIncidentRepository incidentRepository;
    private CompanyChannelRepository channelRepository;

    /** Optional so unit tests / older wiring without channels still boot. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setChannelRepository(CompanyChannelRepository channelRepository) {
        this.channelRepository = channelRepository;
    }

    private volatile List<Map<String, Object>> cached;
    private volatile long cachedAtMs;

    public StatusService(DataSource dataSource, StringRedisTemplate redis, AppProperties appProperties,
                         StatusCheckRecordRepository checkRepository,
                         StatusIncidentRepository incidentRepository) {
        this.dataSource = dataSource;
        this.redis = redis;
        this.appProperties = appProperties;
        this.checkRepository = checkRepository;
        this.incidentRepository = incidentRepository;
    }

    /** Record a probe round every 5 minutes so uptime history is real. */
    @Scheduled(fixedDelay = 300000L, initialDelay = 60000L)
    public void scheduledProbe() {
        try {
            probeAll(true);
        } catch (Exception ex) {
            log.warn("status probe failed: {}", ex.getClass().getSimpleName());
        }
    }

    @Transactional
    public Map<String, Object> publicStatus() {
        List<Map<String, Object>> components = new ArrayList<Map<String, Object>>(probeAll(false));
        components.add(channelsComponent());
        boolean allUp = true;
        boolean anyDown = false;
        for (Map<String, Object> c : components) {
            String s = String.valueOf(c.get("status"));
            if (!"operational".equals(s)) allUp = false;
            if ("down".equals(s)) anyDown = true;
        }
        List<Map<String, Object>> incidents = new ArrayList<Map<String, Object>>();
        for (StatusIncident incident : incidentRepository.findTop50ByOrderByStartedAtDesc()) {
            incidents.add(incidentView(incident));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("overall", allUp ? "operational" : (anyDown ? "outage" : "degraded"));
        out.put("checkedAt", Instant.now().toString());
        out.put("components", components);
        out.put("incidents", incidents);
        out.put("uptimeWindowDays", Integer.valueOf(30));
        return out;
    }

    @Transactional
    public List<Map<String, Object>> probeAll(boolean record) {
        long now = System.currentTimeMillis();
        List<Map<String, Object>> hit = cached;
        if (!record && hit != null && now - cachedAtMs < CACHE_MS) {
            return hit;
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (String component : COMPONENTS) {
            out.add(probe(component, record));
        }
        cached = out;
        cachedAtMs = now;
        return out;
    }

    private Map<String, Object> probe(String component, boolean record) {
        long start = System.currentTimeMillis();
        boolean up;
        String detail;
        try {
            if ("api".equals(component)) {
                up = true;
                detail = "API responding";
            } else if ("database".equals(component)) {
                Connection conn = dataSource.getConnection();
                try {
                    up = conn.isValid(2);
                } finally {
                    conn.close();
                }
                detail = up ? "Database connection OK" : "Database connection invalid";
            } else if ("redis".equals(component)) {
                String pong = redis.execute((RedisCallback<String>) connection -> connection.ping());
                up = "PONG".equalsIgnoreCase(pong == null ? "" : pong);
                detail = up ? "Redis PING OK" : "Redis PING failed";
            } else if ("meta".equals(component)) {
                if (appProperties.getMockMeta().isEnabled()) {
                    up = true;
                    detail = "Meta mock mode (local demo)";
                } else {
                    up = reachable("https://graph.facebook.com/");
                    detail = up ? "Meta Graph reachable" : "Meta Graph unreachable";
                }
            } else {
                if (appProperties.getMockPayment().isEnabled()) {
                    up = true;
                    detail = "Stripe mock mode (local demo)";
                } else {
                    up = reachable("https://api.stripe.com/");
                    detail = up ? "Stripe API reachable" : "Stripe API unreachable";
                }
            }
        } catch (Exception ex) {
            up = false;
            detail = component + " check failed (" + ex.getClass().getSimpleName() + ")";
        }
        long latency = Math.max(0L, System.currentTimeMillis() - start);
        if (record) {
            try {
                StatusCheckRecord row = new StatusCheckRecord();
                row.setComponent(component);
                row.setUp(up);
                row.setLatencyMs(Long.valueOf(latency));
                row.setDetail(detail);
                row.setCheckedAt(Instant.now());
                checkRepository.save(row);
            } catch (Exception ex) {
                log.warn("status record save failed: {}", ex.getClass().getSimpleName());
            }
        }
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("id", component);
        view.put("status", up ? "operational" : "down");
        view.put("detail", detail);
        view.put("latencyMs", Long.valueOf(latency));
        Instant since30 = Instant.now().minus(30, ChronoUnit.DAYS);
        long total = 0;
        long ups = 0;
        List<Map<String, Object>> days = new ArrayList<Map<String, Object>>();
        try {
            total = checkRepository.countByComponentAndCheckedAtGreaterThanEqual(component, since30);
            ups = checkRepository.countByComponentAndUpTrueAndCheckedAtGreaterThanEqual(component, since30);
            days = dailyBars(component, since30);
        } catch (Exception ex) {
            log.warn("uptime read failed: {}", ex.getClass().getSimpleName());
        }
        view.put("uptime30dPct", uptimePct(ups, total));
        view.put("checks30d", Long.valueOf(total));
        view.put("days", days);
        return view;
    }

    /** Null when there is no recorded history yet — never invent 100%. */
    static Double uptimePct(long ups, long total) {
        if (total <= 0) return null;
        return Double.valueOf(Math.round(ups * 10000.0 / total) / 100.0);
    }

    private List<Map<String, Object>> dailyBars(String component, Instant since) {
        Map<LocalDate, long[]> byDay = new LinkedHashMap<LocalDate, long[]>();
        LocalDate today = LocalDate.now(MYT);
        for (int i = 29; i >= 0; i--) {
            byDay.put(today.minusDays(i), new long[]{0L, 0L});
        }
        for (StatusCheckRecord row : checkRepository
                .findByComponentAndCheckedAtGreaterThanEqualOrderByCheckedAtAsc(component, since)) {
            LocalDate day = row.getCheckedAt().atZone(MYT).toLocalDate();
            long[] bucket = byDay.get(day);
            if (bucket == null) continue;
            bucket[1]++;
            if (row.isUp()) bucket[0]++;
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map.Entry<LocalDate, long[]> e : byDay.entrySet()) {
            Map<String, Object> day = new LinkedHashMap<String, Object>();
            day.put("date", e.getKey().toString());
            day.put("uptimePct", uptimePct(e.getValue()[0], e.getValue()[1]));
            day.put("checks", Long.valueOf(e.getValue()[1]));
            out.add(day);
        }
        return out;
    }

    static boolean reachable(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(false);
            int code = conn.getResponseCode();
            return code > 0;
        } catch (Exception ex) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * Channel sync state, aggregate counts only — no company, account or
     * customer data ever leaves here. Derived from real connected channel
     * rows: login present, last sync attempt, last insights outcome.
     */
    Map<String, Object> channelsComponent() {
        List<CompanyChannel> rows = new ArrayList<CompanyChannel>();
        if (channelRepository != null) {
            try {
                rows = channelRepository.findAll();
            } catch (Exception ex) {
                log.warn("channel status read failed: {}", ex.getClass().getSimpleName());
            }
        }
        return channelsView(rows, Instant.now());
    }

    static Map<String, Object> channelsView(List<CompanyChannel> rows, Instant now) {
        long connected = 0;
        long synced24h = 0;
        long failed = 0;
        long partial = 0;
        Instant cutoff = now.minus(24, ChronoUnit.HOURS);
        if (rows != null) {
            for (CompanyChannel row : rows) {
                if (row == null || !row.hasLogin()) continue;
                connected++;
                if (row.getSyncedAt() != null && !row.getSyncedAt().isBefore(cutoff)) synced24h++;
                String state = row.getInsightsStatus() == null ? ""
                        : row.getInsightsStatus().trim().toLowerCase();
                if ("error".equals(state)) failed++;
                else if ("partial".equals(state)) partial++;
            }
        }
        String status;
        String detail;
        if (connected == 0) {
            status = "operational";
            detail = "No connected channels reporting yet";
        } else if (failed > 0 || partial > 0) {
            status = "degraded";
            detail = failed + partial + " of " + connected
                    + " connected channels need attention; " + synced24h + " synced in the last 24 hours";
        } else {
            status = "operational";
            detail = connected + " connected channels; " + synced24h + " synced in the last 24 hours";
        }
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("id", "channels");
        view.put("status", status);
        view.put("detail", detail);
        view.put("latencyMs", Long.valueOf(0L));
        view.put("uptime30dPct", null);
        view.put("checks30d", Long.valueOf(0L));
        view.put("days", new ArrayList<Map<String, Object>>());
        view.put("connectedChannels", Long.valueOf(connected));
        view.put("syncedLast24h", Long.valueOf(synced24h));
        view.put("channelsNeedingAttention", Long.valueOf(failed + partial));
        return view;
    }

    @Transactional
    public Map<String, Object> createIncident(String actor, Map<String, Object> body) {
        StatusIncident incident = new StatusIncident();
        incident.setTitle(required(body, "title", 200));
        incident.setBody(str(body.get("body")));
        incident.setComponent(oneOf(str(body.get("component")), Arrays.asList("api", "database", "redis", "meta", "stripe", "channels", "all"), "all"));
        incident.setStatus(oneOf(str(body.get("status")), Arrays.asList("investigating", "identified", "monitoring", "resolved"), "investigating"));
        incident.setSeverity(oneOf(str(body.get("severity")), Arrays.asList("minor", "major", "critical"), "minor"));
        incident.setCreatedBy(actor);
        if ("resolved".equals(incident.getStatus())) incident.setResolvedAt(Instant.now());
        return incidentView(incidentRepository.save(incident));
    }

    @Transactional
    public Map<String, Object> updateIncident(Long id, Map<String, Object> body) {
        StatusIncident incident = incidentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Incident not found."));
        if (body.get("title") != null) incident.setTitle(required(body, "title", 200));
        if (body.get("body") != null) incident.setBody(str(body.get("body")));
        if (body.get("status") != null) {
            incident.setStatus(oneOf(str(body.get("status")),
                    Arrays.asList("investigating", "identified", "monitoring", "resolved"), incident.getStatus()));
            incident.setResolvedAt("resolved".equals(incident.getStatus()) ? Instant.now() : null);
        }
        if (body.get("severity") != null) {
            incident.setSeverity(oneOf(str(body.get("severity")), Arrays.asList("minor", "major", "critical"), incident.getSeverity()));
        }
        incident.setUpdatedAt(Instant.now());
        return incidentView(incidentRepository.save(incident));
    }

    static Map<String, Object> incidentView(StatusIncident incident) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("id", incident.getId());
        view.put("title", incident.getTitle());
        view.put("body", incident.getBody() == null ? "" : incident.getBody());
        view.put("component", incident.getComponent());
        view.put("status", incident.getStatus());
        view.put("severity", incident.getSeverity());
        view.put("startedAt", incident.getStartedAt() == null ? null : incident.getStartedAt().toString());
        view.put("resolvedAt", incident.getResolvedAt() == null ? null : incident.getResolvedAt().toString());
        view.put("updatedAt", incident.getUpdatedAt() == null ? null : incident.getUpdatedAt().toString());
        return view;
    }

    static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    static String required(Map<String, Object> body, String key, int max) {
        String value = body == null ? "" : str(body.get(key));
        if (value.isEmpty()) throw new IllegalArgumentException(key + " is required.");
        return value.length() > max ? value.substring(0, max) : value;
    }

    static String oneOf(String value, List<String> allowed, String fallback) {
        String clean = value == null ? "" : value.trim().toLowerCase();
        return allowed.contains(clean) ? clean : fallback;
    }
}
