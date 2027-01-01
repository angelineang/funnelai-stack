package com.clinicbot.service;

import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Meta Ads management (Marketing API). Safety rules, never relaxed:
 * campaigns are always created PAUSED, activating (spend) requires an
 * explicit owner confirmation flag from the UI confirm modal, and there
 * is no auto-spend path. Without ads_management / an ad account the API
 * returns an honest permission-missing state plus labelled sample rows
 * for preview; writes are blocked with that reason.
 */
@Service
public class AdsManagementService {

    private static final String GRAPH = "https://graph.facebook.com/v21.0/";
    static final List<String> OBJECTIVES = Arrays.asList(
            "OUTCOME_TRAFFIC", "OUTCOME_ENGAGEMENT", "OUTCOME_LEADS",
            "OUTCOME_SALES", "OUTCOME_AWARENESS", "OUTCOME_APP_PROMOTION");

    private final CompanyChannelRepository channels;
    private final ObjectMapper mapper = new ObjectMapper();
    private final RestTemplate http;

    public AdsManagementService(CompanyChannelRepository channels) {
        this.channels = channels;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(20000);
        this.http = new RestTemplate(factory);
    }

    static boolean scopeGranted(String scopes, String scope) {
        if (scopes == null || scopes.trim().isEmpty()) return false;
        return ("," + scopes.replace(" ", "") + ",").contains("," + scope + ",");
    }

    /** RM major units -> Meta minor units (cents). Null/invalid -> null. */
    static Long budgetCents(Object value) {
        if (value == null) return null;
        try {
            double amount = value instanceof Number
                    ? ((Number) value).doubleValue()
                    : Double.parseDouble(String.valueOf(value).trim());
            if (amount <= 0 || amount > 100000) return null;
            return Long.valueOf(Math.round(amount * 100.0));
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String objective(Object value) {
        String raw = value == null ? "" : String.valueOf(value).trim().toUpperCase(Locale.ROOT);
        return OBJECTIVES.contains(raw) ? raw : "OUTCOME_TRAFFIC";
    }

    static boolean confirmed(Map<String, Object> body) {
        return body != null && Boolean.TRUE.equals(body.get("confirmed"));
    }

    static final List<String> DATE_PRESETS = Arrays.asList(
            "today", "yesterday", "last_7d", "last_30d", "last_90d", "this_month", "last_month");

    static String datePreset(Object value) {
        String raw = value == null ? "" : String.valueOf(value).trim().toLowerCase(Locale.ROOT);
        return DATE_PRESETS.contains(raw) ? raw : "last_30d";
    }

    // Result priority mirrors what Ads Manager shows per objective: leads and
    // messaging conversations first, never a double-counted sum of all actions.
    static final List<String> RESULT_TYPES = Arrays.asList(
            "lead", "offsite_conversion.fb_pixel_lead",
            "onsite_conversion.messaging_conversation_started_7d",
            "onsite_conversion.messaging_first_reply",
            "offsite_conversion.fb_pixel_purchase", "purchase",
            "offsite_conversion.fb_pixel_complete_registration", "complete_registration",
            "landing_page_view", "link_click", "post_engagement", "page_engagement", "video_view");

    /** Returns [count, actionType] for the primary result, or null when no actions. */
    static Object[] primaryResult(JsonNode actions) {
        if (actions == null || !actions.isArray() || actions.size() == 0) return null;
        Map<String, Double> byType = new LinkedHashMap<String, Double>();
        for (JsonNode action : actions) {
            try {
                byType.put(action.path("action_type").asText(""),
                        Double.valueOf(Double.parseDouble(action.path("value").asText("0"))));
            } catch (RuntimeException ignored) {}
        }
        for (String type : RESULT_TYPES) {
            Double value = byType.get(type);
            if (value != null) return new Object[]{Long.valueOf(Math.round(value.doubleValue())), type};
        }
        // Unknown objective: show the largest single action, still no double count.
        String bestType = null; double best = -1;
        for (Map.Entry<String, Double> e : byType.entrySet()) {
            if (e.getValue().doubleValue() > best) { best = e.getValue().doubleValue(); bestType = e.getKey(); }
        }
        return bestType == null ? null : new Object[]{Long.valueOf(Math.round(best)), bestType};
    }

    /** Value of one action_type in an insights actions array, or null. */
    static Long actionValue(JsonNode actions, String... types) {
        if (actions == null || !actions.isArray()) return null;
        for (JsonNode action : actions) {
            String type = action.path("action_type").asText("");
            for (String wanted : types) {
                if (wanted.equals(type)) {
                    try { return Long.valueOf(Math.round(Double.parseDouble(action.path("value").asText("0")))); }
                    catch (RuntimeException e) { return null; }
                }
            }
        }
        return null;
    }

    /** outbound_clicks is an action array; sum its values, or null when absent. */
    static Long outboundClicks(JsonNode outbound) {
        if (outbound == null || !outbound.isArray() || outbound.size() == 0) return null;
        long total = 0;
        for (JsonNode node : outbound) {
            try { total += Math.round(Double.parseDouble(node.path("value").asText("0"))); }
            catch (RuntimeException ignored) {}
        }
        return Long.valueOf(total);
    }

    /**
     * Shop clicks as Ads Manager shows them: link clicks that stayed inside
     * Meta (Shop) instead of going outbound to the website. Explicit shop
     * action wins; otherwise link clicks minus outbound clicks, never below 0.
     */
    static Long shopClicks(JsonNode actions, String inlineLinkClicks, JsonNode outbound) {
        Long explicit = actionValue(actions, "onsite_conversion.shop_click", "shop_click", "shop_clicks");
        if (explicit != null) return explicit;
        Long out = outboundClicks(outbound);
        if (out == null || inlineLinkClicks == null || inlineLinkClicks.trim().isEmpty()) return null;
        try {
            long link = Math.round(Double.parseDouble(inlineLinkClicks.trim()));
            return Long.valueOf(Math.max(0L, link - out.longValue()));
        } catch (RuntimeException e) { return null; }
    }

    static Double costPerResult(String spend, long results) {
        if (results <= 0 || spend == null) return null;
        try { return Double.valueOf(Double.parseDouble(spend) / results); }
        catch (RuntimeException e) { return null; }
    }

    static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");

    /** Parse UI datetime-local (KL time) or ISO instant -> epoch seconds. Null/blank -> null, invalid -> -1. */
    static Long scheduleEpoch(Object value) {
        if (value == null || String.valueOf(value).trim().isEmpty()) return null;
        String raw = String.valueOf(value).trim();
        try {
            if (raw.matches("\\d{10,13}")) {
                long n = Long.parseLong(raw);
                return Long.valueOf(n > 9999999999L ? n / 1000 : n);
            }
            try { return Long.valueOf(Instant.parse(raw).getEpochSecond()); } catch (RuntimeException ignored) {}
            try { return Long.valueOf(OffsetDateTime.parse(raw).toEpochSecond()); } catch (RuntimeException ignored) {}
            try { return Long.valueOf(OffsetDateTime.parse(raw,
                    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssZ")).toEpochSecond()); } catch (RuntimeException ignored) {}
            return Long.valueOf(LocalDateTime.parse(raw).atZone(KL).toEpochSecond());
        } catch (RuntimeException e) { return Long.valueOf(-1); }
    }

    static String scheduleStatus(String status, Long startEpoch, Long endEpoch, long nowEpoch) {
        if (endEpoch != null && endEpoch.longValue() <= nowEpoch) return "ENDED";
        if (!"ACTIVE".equals(status)) return "PAUSED";
        if (startEpoch != null && startEpoch.longValue() > nowEpoch) return "SCHEDULED";
        return "RUNNING";
    }

    private CompanyChannel facebook(Tenant tenant) {
        return channels.findByTenantIdAndPlatform(tenant.getId(), "facebook").orElse(null);
    }

    private static Map<String, Object> sample(String id, String name, String status,
                                              String objective, long dailyBudgetCents) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", id);
        row.put("name", name);
        row.put("status", status);
        row.put("effectiveStatus", status);
        row.put("objective", objective);
        row.put("dailyBudget", Long.valueOf(dailyBudgetCents));
        row.put("sample", Boolean.TRUE);
        return row;
    }

    static List<Map<String, Object>> sampleCampaigns() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        rows.add(sample("sample-1", "Click-to-WhatsApp facial promo", "PAUSED", "OUTCOME_LEADS", 3000));
        rows.add(sample("sample-2", "Reels views boost", "PAUSED", "OUTCOME_ENGAGEMENT", 2000));
        return rows;
    }

    private Map<String, Object> base(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        CompanyChannel row = facebook(tenant);
        String token = row == null || row.getAccessToken() == null ? "" : row.getAccessToken().trim();
        String scopes = row == null ? "" : row.getGrantedScopes();
        out.put("adsRead", Boolean.valueOf(scopeGranted(scopes, "ads_read")));
        out.put("adsManagement", Boolean.valueOf(scopeGranted(scopes, "ads_management")));
        out.put("_token", token);
        if (token.isEmpty()) {
            out.put("status", "not-connected");
            out.put("note", "Connect Facebook to manage ads here.");
        } else if (!scopeGranted(scopes, "ads_management")) {
            out.put("status", "permission-missing");
            out.put("note", "Connect Facebook to manage ads here.");
        }
        return out;
    }

    public Map<String, Object> view(Tenant tenant) { return view(tenant, "last_30d"); }

    public Map<String, Object> view(Tenant tenant, String range) {
        String preset = datePreset(range);
        Map<String, Object> out = base(tenant);
        String token = String.valueOf(out.remove("_token"));
        out.put("datePreset", preset);
        if (out.containsKey("status")) {
            out.put("campaigns", sampleCampaigns());
            out.put("adsets", new ArrayList<Object>());
            out.put("ads", new ArrayList<Object>());
            out.put("sample", Boolean.TRUE);
            return out;
        }
        try {
            JsonNode accounts = graphGet("me/adaccounts?fields=id,name,account_status,currency&limit=5", token).path("data");
            if (!accounts.isArray() || accounts.size() == 0) {
                out.put("status", "no-ad-account");
                out.put("note", "Connect Facebook to manage ads here.");
                out.put("campaigns", sampleCampaigns());
                out.put("adsets", new ArrayList<Object>());
                out.put("ads", new ArrayList<Object>());
                out.put("sample", Boolean.TRUE);
                return out;
            }
            JsonNode account = accounts.get(0);
            String actId = account.path("id").asText("");
            out.put("accountId", actId);
            out.put("accountName", account.path("name").asText(""));
            out.put("currency", account.path("currency").asText("MYR"));
            out.put("campaigns", rows(graphGet(actId + "/campaigns?fields=id,name,objective,status,effective_status,daily_budget,lifetime_budget,start_time,stop_time&limit=100", token)));
            out.put("adsets", rows(graphGet(actId + "/adsets?fields=id,name,campaign_id,status,effective_status,daily_budget,lifetime_budget,start_time,end_time&limit=100", token)));
            out.put("ads", rows(graphGet(actId + "/ads?fields=id,name,campaign_id,adset_id,status,effective_status,created_time&limit=100", token)));
            mergeInsights(out, actId, token, preset);
            out.put("status", "ok");
            out.put("sample", Boolean.FALSE);
            out.put("note", "New ads start paused. Nothing spends until you confirm.");
            return out;
        } catch (RuntimeException e) {
            out.put("status", "unavailable");
            out.put("note", "Ads could not be loaded right now. Please try again later.");
            out.put("campaigns", sampleCampaigns());
            out.put("adsets", new ArrayList<Object>());
            out.put("ads", new ArrayList<Object>());
            out.put("sample", Boolean.TRUE);
            return out;
        }
    }


    /** Results per campaign/ad set/ad for the chosen range; failure leaves dashes, never breaks the list. */
    private void mergeInsights(Map<String, Object> out, String actId, String token, String preset) {
        mergeLevel(out, "campaigns", "campaign", "campaign_id", actId, token, preset);
        mergeLevel(out, "adsets", "adset", "adset_id", actId, token, preset);
        mergeLevel(out, "ads", "ad", "ad_id", actId, token, preset);
    }

    @SuppressWarnings("unchecked")
    private void mergeLevel(Map<String, Object> out, String key, String level,
                            String idField, String actId, String token, String preset) {
        try {
            JsonNode data = graphGet(actId + "/insights?level=" + level
                    + "&date_preset=" + preset + "&fields=" + idField
                    + ",spend,impressions,reach,frequency,cpm,clicks,cpc,ctr,inline_link_clicks,inline_link_click_ctr,cost_per_inline_link_click,outbound_clicks,actions&limit=200", token).path("data");
            if (!data.isArray()) return;
            Map<String, JsonNode> byId = new LinkedHashMap<String, JsonNode>();
            for (JsonNode node : data) byId.put(node.path(idField).asText(""), node);
            Object rowsObj = out.get(key);
            if (!(rowsObj instanceof List)) return;
            for (Object rowObj : (List<Object>) rowsObj) {
                if (!(rowObj instanceof Map)) continue;
                Map<String, Object> row = (Map<String, Object>) rowObj;
                JsonNode insight = byId.get(String.valueOf(row.get("id")));
                if (insight == null) continue;
                row.put("spend", insight.path("spend").asText(""));
                row.put("amountSpent", insight.path("spend").asText(""));
                row.put("impressions", insight.path("impressions").asText(""));
                row.put("reach", insight.path("reach").asText(""));
                row.put("frequency", insight.path("frequency").asText(""));
                row.put("cpm", insight.path("cpm").asText(""));
                row.put("clicks", insight.path("clicks").asText(""));
                String linkClicks = insight.path("inline_link_clicks").asText("");
                row.put("linkClicks", linkClicks);
                row.put("clicksAll", insight.path("clicks").asText(""));
                row.put("cpcLink", insight.path("cost_per_inline_link_click").asText(""));
                row.put("ctrLink", insight.path("inline_link_click_ctr").asText(""));
                row.put("costPerClick", insight.path("cpc").asText(""));
                row.put("ctrAll", insight.path("ctr").asText(""));
                Long outbound = outboundClicks(insight.path("outbound_clicks"));
                if (outbound != null) row.put("outboundClicks", outbound);
                Long shop = shopClicks(insight.path("actions"), linkClicks, insight.path("outbound_clicks"));
                if (shop != null) row.put("shopClicks", shop);
                Long landing = actionValue(insight.path("actions"), "landing_page_view");
                if (landing != null) row.put("landingPageViews", landing);
                Object[] result = primaryResult(insight.path("actions"));
                if (result != null) {
                    long results = ((Long) result[0]).longValue();
                    row.put("results", Long.valueOf(results));
                    row.put("resultType", String.valueOf(result[1]));
                    Double cost = costPerResult(insight.path("spend").asText(""), results);
                    if (cost != null) row.put("costPerResult", cost);
                }
            }
        } catch (RuntimeException ignored) {
            // Results are optional; the ads list still works without them.
        }
    }

    /** Duplicate a campaign/ad set/ad as a paused copy. Never spends. */
    public Map<String, Object> duplicate(Tenant tenant, String kind, String id) {
        Map<String, Object> state = new LinkedHashMap<String, Object>();
        String token = requireWritable(tenant, state);
        if (id == null || id.startsWith("sample-")) {
            throw new IllegalStateException("Sample ads cannot be duplicated.");
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("status_option", "PAUSED");
        if ("campaigns".equals(kind)) form.add("deep_copy", "false");
        JsonNode created = graphPost(id + "/copies", token, form);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", created.path("id").asText(created.path("copied_campaign_id").asText("")));
        out.put("status", "PAUSED");
        out.put("note", "Copy created paused. It will not spend until you confirm.");
        return out;
    }

    private String requireWritable(Tenant tenant, Map<String, Object> state) {
        Map<String, Object> check = base(tenant);
        String token = String.valueOf(check.remove("_token"));
        if (check.containsKey("status")) {
            throw new IllegalStateException(String.valueOf(check.get("note")));
        }
        state.putAll(check);
        return token;
    }

    private String adAccountId(String token) {
        JsonNode accounts = graphGet("me/adaccounts?fields=id&limit=5", token).path("data");
        if (!accounts.isArray() || accounts.size() == 0) {
            throw new IllegalStateException("Connect Facebook to manage ads here.");
        }
        return accounts.get(0).path("id").asText("");
    }

    public Map<String, Object> createCampaign(Tenant tenant, Map<String, Object> body) {
        Map<String, Object> state = new LinkedHashMap<String, Object>();
        String token = requireWritable(tenant, state);
        String name = body == null ? "" : String.valueOf(body.getOrDefault("name", "")).trim();
        if (name.isEmpty()) throw new IllegalArgumentException("Campaign name is required.");
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        form.add("name", name);
        form.add("objective", objective(body.get("objective")));
        form.add("status", "PAUSED"); // always paused: no auto-spend, ever
        form.add("special_ad_categories", "[]");
        Long cents = budgetCents(body.get("dailyBudget"));
        if (cents != null) form.add("daily_budget", String.valueOf(cents));
        JsonNode created = graphPost(adAccountId(token) + "/campaigns", token, form);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", created.path("id").asText(""));
        out.put("name", name);
        out.put("status", "PAUSED");
        out.put("note", "Campaign created paused. It will not spend until you confirm.");
        return out;
    }

    /** Edit campaign/adset/ad: name, daily budget (campaign/adset), status. */
    public Map<String, Object> update(Tenant tenant, String kind, String id, Map<String, Object> body) {
        Map<String, Object> state = new LinkedHashMap<String, Object>();
        String token = requireWritable(tenant, state);
        if (id == null || id.startsWith("sample-")) {
            throw new IllegalStateException("Sample ads cannot be edited.");
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
        if (body != null && body.get("name") != null
                && !String.valueOf(body.get("name")).trim().isEmpty()) {
            form.add("name", String.valueOf(body.get("name")).trim());
        }
        Long cents = body == null ? null : budgetCents(body.get("dailyBudget"));
        if (cents != null && !"ads".equals(kind)) {
            form.add("daily_budget", String.valueOf(cents));
        }
        String status = body == null ? "" : String.valueOf(body.getOrDefault("status", ""))
                .trim().toUpperCase(Locale.ROOT);
        if ("ACTIVE".equals(status) && !confirmed(body)) {
            throw new IllegalArgumentException(
                    "Activating an ad can spend money. Owner confirmation is required.");
        }
        if ("ACTIVE".equals(status) || "PAUSED".equals(status)) {
            form.add("status", status);
        }
        // Schedule lives at ad-set level in Meta (start_time/end_time).
        // end_time stops delivery automatically = auto-pause at end.
        if ("adsets".equals(kind) && body != null
                && (body.containsKey("startTime") || body.containsKey("endTime"))) {
            Long start = scheduleEpoch(body.get("startTime"));
            Long end = scheduleEpoch(body.get("endTime"));
            if ((start != null && start.longValue() < 0) || (end != null && end.longValue() < 0)) {
                throw new IllegalArgumentException("Schedule date/time is invalid.");
            }
            if (start != null && end != null && end.longValue() <= start.longValue()) {
                throw new IllegalArgumentException("Schedule end must be after start.");
            }
            if (end != null && end.longValue() <= Instant.now().getEpochSecond()) {
                throw new IllegalArgumentException("Schedule end must be in the future.");
            }
            boolean activateOnSchedule = Boolean.TRUE.equals(body.get("activateOnSchedule"));
            if (activateOnSchedule && !confirmed(body)) {
                throw new IllegalArgumentException(
                        "Scheduling activation can spend money. Owner confirmation is required.");
            }
            if (start != null) form.add("start_time", String.valueOf(start));
            if (end != null) form.add("end_time", String.valueOf(end));
            if (activateOnSchedule && !"ACTIVE".equals(status)) form.add("status", "ACTIVE");
        }
        if (form.isEmpty()) throw new IllegalArgumentException("Nothing to update.");
        graphPost(id, token, form);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", id);
        out.put("updated", Boolean.TRUE);
        if (!status.isEmpty()) out.put("status", status);
        return out;
    }

    private List<Map<String, Object>> rows(JsonNode response) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        JsonNode data = response.path("data");
        if (!data.isArray()) return out;
        for (JsonNode node : data) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            node.fields().forEachRemaining(entry -> {
                JsonNode value = entry.getValue();
                row.put(entry.getKey(), value.isNumber() ? value.numberValue() : value.asText(""));
            });
            // Normalise snake_case budget/status keys for the UI.
            if (row.containsKey("daily_budget")) row.put("dailyBudget", row.get("daily_budget"));
            if (row.containsKey("lifetime_budget")) row.put("lifetimeBudget", row.get("lifetime_budget"));
            row.put("delivery", String.valueOf(row.getOrDefault("effective_status", row.getOrDefault("status", ""))));
            if (row.containsKey("effective_status")) row.put("effectiveStatus", row.get("effective_status"));
            if (row.containsKey("campaign_id")) row.put("campaignId", row.get("campaign_id"));
            if (row.containsKey("adset_id")) row.put("adsetId", row.get("adset_id"));
            Long startEpoch = scheduleEpoch(row.get("start_time"));
            Long endEpoch = scheduleEpoch(row.containsKey("end_time") ? row.get("end_time") : row.get("stop_time"));
            if (startEpoch != null && startEpoch.longValue() > 0) {
                row.put("startTime", Instant.ofEpochSecond(startEpoch.longValue()).toString());
            }
            if (endEpoch != null && endEpoch.longValue() > 0) {
                row.put("endTime", Instant.ofEpochSecond(endEpoch.longValue()).toString());
            }
            row.put("scheduleStatus", scheduleStatus(String.valueOf(row.get("status")),
                    startEpoch, endEpoch, Instant.now().getEpochSecond()));
            out.add(row);
        }
        return out;
    }

    private JsonNode graphGet(String path, String token) {
        try {
            String separator = path.contains("?") ? "&" : "?";
            String body = http.getForObject(GRAPH + path + separator + "access_token=" + enc(token), String.class);
            return mapper.readTree(body == null ? "{}" : body);
        } catch (Exception e) {
            throw new IllegalStateException(describe(e), e);
        }
    }

    private JsonNode graphPost(String path, String token, MultiValueMap<String, String> form) {
        try {
            form.add("access_token", token);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
            String body = http.postForObject(GRAPH + path,
                    new HttpEntity<MultiValueMap<String, String>>(form, headers), String.class);
            return mapper.readTree(body == null ? "{}" : body);
        } catch (Exception e) {
            throw new IllegalStateException(describe(e), e);
        }
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return value;
        }
    }

    static String describe(Throwable e) {
        if (e instanceof RestClientResponseException) {
            String body = ((RestClientResponseException) e).getResponseBodyAsString();
            if (body != null && body.contains("\"message\"")) {
                int start = body.indexOf("\"message\"");
                String slice = body.substring(start, Math.min(body.length(), start + 220));
                return slice.replaceAll("[{}\"]", " ").trim();
            }
            return "Meta error " + ((RestClientResponseException) e).getRawStatusCode();
        }
        String message = e.getMessage();
        return message == null ? "request failed" : message;
    }
}
