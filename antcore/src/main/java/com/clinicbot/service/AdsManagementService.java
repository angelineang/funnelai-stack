package com.clinicbot.service;

import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyChannelRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.core.io.ByteArrayResource;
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

    /** Lowercase letters/digits/spaces only, for matching business names. */
    static String normalizeName(String value) {
        if (value == null) return "";
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim().replaceAll(" +", " ");
    }

    static String normalizeAccountId(String value) {
        if (value == null) return "";
        String id = value.trim();
        return id.startsWith("act_") ? id.substring(4) : id;
    }

    /** How well an ad account name matches the connected Page / company name. */
    static int accountMatchScore(String accountName, String businessName, List<String> hints) {
        int best = 0;
        String[] candidates = {normalizeName(accountName), normalizeName(businessName)};
        if (hints != null) for (String hintRaw : hints) {
            String hint = normalizeName(hintRaw);
            if (hint.isEmpty()) continue;
            for (String candidate : candidates) {
                if (candidate.isEmpty()) continue;
                if (candidate.equals(hint)) best = Math.max(best, 100);
                else if (candidate.contains(hint) || hint.contains(candidate)) best = Math.max(best, 80);
                else {
                    // Token overlap, e.g. "NUVO CLINIC" vs hint "Nuvo Clinic".
                    String[] hintTokens = hint.split(" ");
                    int matched = 0;
                    for (String token : hintTokens) {
                        if (token.length() >= 3 && (" " + candidate + " ").contains(" " + token + " ")) matched++;
                    }
                    if (matched > 0) best = Math.max(best, 40 + (40 * matched / Math.max(1, hintTokens.length)));
                }
            }
        }
        return best;
    }

    /**
     * Pick which ad account to show. The login can reach many accounts
     * (agencies, old clients) and Meta returns them in no useful order, so
     * never blindly take the first: explicit owner choice wins, then the
     * account whose name matches the connected Page/company, then the first
     * active account.
     */
    static JsonNode chooseAccount(JsonNode accounts, String requestedId, List<String> hints) {
        if (accounts == null || !accounts.isArray() || accounts.size() == 0) return null;
        String wanted = normalizeAccountId(requestedId);
        if (!wanted.isEmpty()) {
            for (JsonNode account : accounts) {
                if (wanted.equals(normalizeAccountId(account.path("id").asText("")))) return account;
            }
        }
        JsonNode best = null; int bestScore = 0;
        for (JsonNode account : accounts) {
            int score = accountMatchScore(account.path("name").asText(""),
                    account.path("business_name").asText(""), hints);
            if (score > bestScore) { bestScore = score; best = account; }
        }
        if (best != null && bestScore >= 40) return best;
        for (JsonNode account : accounts) {
            if (account.path("account_status").asInt(0) == 1) return account;
        }
        return accounts.get(0);
    }

    private List<String> accountHints(Tenant tenant) {
        List<String> hints = new ArrayList<String>();
        CompanyChannel channel = facebook(tenant);
        if (channel != null && channel.getAccountName() != null) hints.add(channel.getAccountName());
        if (tenant != null && tenant.getName() != null) hints.add(tenant.getName());
        return hints;
    }

    /** All ad accounts this login can reach (paged), not just the first few. */
    private com.fasterxml.jackson.databind.node.ArrayNode listAdAccounts(String token) {
        com.fasterxml.jackson.databind.node.ArrayNode all = mapper.createArrayNode();
        String after = "";
        for (int page = 0; page < 5; page++) {
            String path = "me/adaccounts?fields=id,name,account_status,currency,business_name&limit=100"
                    + (after.isEmpty() ? "" : "&after=" + after);
            JsonNode response = graphGet(path, token);
            JsonNode data = response.path("data");
            if (data.isArray()) for (JsonNode node : data) all.add(node);
            after = response.path("paging").path("cursors").path("after").asText("");
            if (after.isEmpty() || !response.path("paging").has("next")) break;
        }
        return all;
    }

    private List<Map<String, Object>> accountRows(JsonNode accounts) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (accounts != null && accounts.isArray()) for (JsonNode account : accounts) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", account.path("id").asText(""));
            row.put("name", account.path("name").asText(""));
            row.put("currency", account.path("currency").asText("MYR"));
            row.put("status", Integer.valueOf(account.path("account_status").asInt(0)));
            rows.add(row);
        }
        return rows;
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

    public Map<String, Object> view(Tenant tenant) { return view(tenant, "last_30d", null); }

    public Map<String, Object> view(Tenant tenant, String range) { return view(tenant, range, null); }

    public Map<String, Object> view(Tenant tenant, String range, String requestedAccountId) {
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
            JsonNode accounts = listAdAccounts(token);
            out.put("accounts", accountRows(accounts));
            if (!accounts.isArray() || accounts.size() == 0) {
                out.put("status", "no-ad-account");
                out.put("note", "Connect Facebook to manage ads here.");
                out.put("campaigns", sampleCampaigns());
                out.put("adsets", new ArrayList<Object>());
                out.put("ads", new ArrayList<Object>());
                out.put("sample", Boolean.TRUE);
                return out;
            }
            JsonNode account = chooseAccount(accounts, requestedAccountId, accountHints(tenant));
            String actId = account.path("id").asText("");
            out.put("accountId", actId);
            out.put("accountMatched", Boolean.valueOf(
                    normalizeAccountId(requestedAccountId).equals(normalizeAccountId(actId))
                    || accountMatchScore(account.path("name").asText(""),
                            account.path("business_name").asText(""), accountHints(tenant)) >= 40));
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
                    + "&date_preset=" + preset + "&action_attribution_windows=[%227d_click%22,%221d_view%22]&fields=date_start,date_stop," + idField
                    + ",spend,impressions,reach,frequency,cpm,clicks,cpc,ctr,inline_link_clicks,inline_link_click_ctr,cost_per_inline_link_click,outbound_clicks,actions,video_play_actions,video_avg_time_watched_actions,video_p25_watched_actions,video_p50_watched_actions,video_p75_watched_actions,video_p95_watched_actions,video_p100_watched_actions,video_thruplay_watched_actions&limit=200", token).path("data");
            if (!data.isArray()) return;
            if (data.size() > 0) {
                out.put("dateStart", data.get(0).path("date_start").asText(""));
                out.put("dateStop", data.get(0).path("date_stop").asText(""));
                out.put("attribution", "7-day click, 1-day view");
            }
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
                putVideo(row, insight);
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



    static void putVideo(Map<String, Object> row, JsonNode insight) {
        Long plays = actionValue(insight.path("video_play_actions"), "video_view");
        if (plays == null) plays = actionValue(insight.path("actions"), "video_view");
        Long thru = actionValue(insight.path("video_thruplay_watched_actions"), "video_view");
        Long p50 = actionValue(insight.path("video_p50_watched_actions"), "video_view");
        Long p100 = actionValue(insight.path("video_p100_watched_actions"), "video_view");
        Double avg = actionDouble(insight.path("video_avg_time_watched_actions"));
        if (plays != null) row.put("videoPlays", plays);
        if (thru != null) row.put("videoThruplays", thru);
        if (p50 != null) row.put("videoP50", p50);
        if (p100 != null) row.put("videoP100", p100);
        if (avg != null) row.put("videoAvgSeconds", avg);
        double impressions = parseDouble(insight.path("impressions").asText(""));
        if (plays != null && impressions > 0) row.put("hookRate", plays * 100.0 / impressions);
        if (plays != null && plays > 0 && thru != null) row.put("holdRate", thru * 100.0 / plays);
        if (plays != null && avg != null) row.put("videoWatchSeconds", plays * avg);
    }
    static Double actionDouble(JsonNode actions) {
        if (!actions.isArray()) return null;
        for (JsonNode a : actions) {
            double v = parseDouble(a.path("value").asText(""));
            if (v > 0) return Double.valueOf(v);
        }
        return null;
    }
    static double parseDouble(String v) {
        try { return v == null || v.isEmpty() ? 0 : Double.parseDouble(v); }
        catch (RuntimeException e) { return 0; }
    }

    /** Row detail: daily performance, video metrics, activity history. */
    public Map<String, Object> detail(Tenant tenant, String kind, String id, String range, String accountId) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        Map<String, Object> view = view(tenant, range, accountId);
        out.put("status", view.get("status")); out.put("accountName", view.get("accountName"));
        out.put("currency", view.get("currency")); out.put("datePreset", view.get("datePreset"));
        String key = "adsets".equals(kind) ? "adsets" : "ads".equals(kind) ? "ads" : "campaigns";
        Map<String, Object> item = null;
        Object rowsObj = view.get(key);
        if (rowsObj instanceof List) for (Object o : (List<Object>) rowsObj)
            if (o instanceof Map && id.equals(String.valueOf(((Map<String,Object>)o).get("id")))) item = (Map<String,Object>) o;
        out.put("item", item);
        out.put("daily", new ArrayList<Object>()); out.put("activity", new ArrayList<Object>());
        if (item == null || !"ok".equals(String.valueOf(view.get("status")))) return out;
        String token = "";
        CompanyChannel row = facebook(tenant);
        if (row != null && row.getAccessToken() != null) token = row.getAccessToken().trim();
        try {
            JsonNode data = graphGet(id + "/insights?date_preset=" + datePreset(range)
                + "&time_increment=1&fields=date_start,spend,impressions,reach,frequency,cpm,clicks,cpc,ctr,inline_link_clicks,inline_link_click_ctr,cost_per_inline_link_click,actions,video_play_actions,video_avg_time_watched_actions,video_thruplay_watched_actions&limit=200", token).path("data");
            List<Object> daily = new ArrayList<Object>();
            if (data.isArray()) for (JsonNode n : data) {
                Map<String,Object> d = new LinkedHashMap<String,Object>();
                d.put("date", n.path("date_start").asText("")); d.put("spend", n.path("spend").asText(""));
                d.put("impressions", n.path("impressions").asText("")); d.put("reach", n.path("reach").asText(""));
                d.put("clicks", n.path("inline_link_clicks").asText("")); d.put("cpm", n.path("cpm").asText(""));
                d.put("cpc", n.path("cost_per_inline_link_click").asText("")); d.put("ctr", n.path("inline_link_click_ctr").asText(""));
                Object[] r = primaryResult(n.path("actions"));
                if (r != null) { d.put("results", r[0]); d.put("resultType", r[1]); }
                putVideo(d, n); daily.add(d);
            }
            out.put("daily", daily);
        } catch (RuntimeException ignored) { }
        try {
            JsonNode acts = graphGet(id + "/activities?fields=event_time,event_type,extra_data,actor_name&limit=30", token).path("data");
            List<Object> activity = new ArrayList<Object>();
            if (acts.isArray()) for (JsonNode n : acts) {
                Map<String,Object> a = new LinkedHashMap<String,Object>();
                a.put("time", n.path("event_time").asText("")); a.put("type", n.path("event_type").asText(""));
                a.put("actor", n.path("actor_name").asText("")); activity.add(a);
            }
            out.put("activity", activity);
        } catch (RuntimeException ignored) {
            out.put("activityNote", "Activity history is not available from Meta for this item.");
        }
        return out;
    }

    static String optimizationGoal(String objective, String destination) {
        if ("WHATSAPP".equals(destination)) return "CONVERSATIONS";
        if ("OUTCOME_LEADS".equals(objective)) return "LEAD_GENERATION";
        if ("OUTCOME_SALES".equals(objective)) return "OFFSITE_CONVERSIONS";
        if ("OUTCOME_ENGAGEMENT".equals(objective)) return "POST_ENGAGEMENT";
        if ("OUTCOME_AWARENESS".equals(objective)) return "REACH";
        if ("OUTCOME_APP_PROMOTION".equals(objective)) return "APP_INSTALLS";
        return "LINK_CLICKS";
    }

    static String ctaType(Object value) {
        String raw = value == null ? "" : String.valueOf(value).trim().toUpperCase(Locale.ROOT);
        if (Arrays.asList("WHATSAPP_MESSAGE", "LEARN_MORE", "SHOP_NOW", "SIGN_UP", "SEND_MESSAGE", "CALL_NOW").contains(raw)) return raw;
        return "LEARN_MORE";
    }

    static int clampAge(Object value, int fallback) {
        try {
            int age = (int) Math.round(Double.parseDouble(String.valueOf(value)));
            return Math.max(18, Math.min(65, age));
        } catch (RuntimeException e) { return fallback; }
    }

    /** Targeting JSON for Meta: location, age, gender, placements. Plain inputs only. */
    static String targetingJson(Map<String, Object> body, ObjectMapper mapper) {
        Map<String, Object> targeting = new LinkedHashMap<String, Object>();
        String location = body == null ? "" : String.valueOf(body.getOrDefault("location", "")).trim();
        Map<String, Object> geo = new LinkedHashMap<String, Object>();
        String locationKey = body == null ? "" : String.valueOf(body.getOrDefault("locationKey", "")).trim();
        String locationType = body == null ? "" : String.valueOf(body.getOrDefault("locationType", "")).trim().toLowerCase(Locale.ROOT);
        if (!locationKey.isEmpty() && Arrays.asList("country", "region", "city", "zip").contains(locationType)) {
            Map<String, Object> place = new LinkedHashMap<String, Object>();
            place.put("key", locationKey);
            if ("city".equals(locationType)) { place.put("radius", Integer.valueOf(25)); place.put("distance_unit", "kilometer"); }
            geo.put(locationType.equals("country") ? "countries" : locationType.equals("region") ? "regions" : locationType.equals("city") ? "cities" : "zips",
                    Arrays.asList("country".equals(locationType) ? locationKey : place));
        } else if (location.isEmpty() || "malaysia".equalsIgnoreCase(location) || "my".equalsIgnoreCase(location)) {
            geo.put("countries", Arrays.asList("MY"));
        } else if (location.matches("[A-Za-z]{2}")) {
            geo.put("countries", Arrays.asList(location.toUpperCase(Locale.ROOT)));
        } else {
            Map<String, Object> custom = new LinkedHashMap<String, Object>();
            custom.put("address_string", location + ", Malaysia");
            custom.put("radius", Integer.valueOf(25));
            custom.put("distance_unit", "kilometer");
            geo.put("custom_locations", Arrays.asList(custom));
            geo.put("location_types", Arrays.asList("home", "recent"));
        }
        targeting.put("geo_locations", geo);
        int ageMin = clampAge(body == null ? null : body.get("ageMin"), 18);
        int ageMax = clampAge(body == null ? null : body.get("ageMax"), 65);
        if (ageMax < ageMin) ageMax = ageMin;
        targeting.put("age_min", Integer.valueOf(ageMin));
        targeting.put("age_max", Integer.valueOf(ageMax));
        String gender = body == null ? "" : String.valueOf(body.getOrDefault("gender", "all")).trim().toLowerCase(Locale.ROOT);
        if ("male".equals(gender) || "men".equals(gender)) targeting.put("genders", Arrays.asList(Integer.valueOf(1)));
        else if ("female".equals(gender) || "women".equals(gender)) targeting.put("genders", Arrays.asList(Integer.valueOf(2)));
        List<String> platforms = new ArrayList<String>();
        Object placements = body == null ? null : body.get("placements");
        String placementText = placements == null ? "facebook,instagram" : String.valueOf(placements).toLowerCase(Locale.ROOT);
        if (placementText.contains("facebook")) platforms.add("facebook");
        if (placementText.contains("instagram")) platforms.add("instagram");
        if (platforms.isEmpty()) platforms.add("facebook");
        targeting.put("publisher_platforms", platforms);
        String fbPos = body == null ? "" : String.valueOf(body.getOrDefault("fbPositions", "feed")).toLowerCase(Locale.ROOT);
        String igPos = body == null ? "" : String.valueOf(body.getOrDefault("igPositions", "stream,reels")).toLowerCase(Locale.ROOT);
        if (platforms.contains("facebook")) {
            List<String> positions = new ArrayList<String>();
            for (String pos : Arrays.asList("feed", "video_feeds", "story", "reels", "search")) if (fbPos.contains(pos)) positions.add(pos);
            targeting.put("facebook_positions", positions.isEmpty() ? Arrays.asList("feed") : positions);
        }
        if (platforms.contains("instagram")) {
            List<String> positions = new ArrayList<String>();
            for (String pos : Arrays.asList("stream", "story", "reels", "explore")) if (igPos.contains(pos)) positions.add(pos);
            targeting.put("instagram_positions", positions.isEmpty() ? Arrays.asList("stream") : positions);
        }
        Object interestsObj = body == null ? null : body.get("interests");
        if (interestsObj instanceof List && !((List<?>) interestsObj).isEmpty()) {
            List<Map<String, Object>> interests = new ArrayList<Map<String, Object>>();
            for (Object item : (List<?>) interestsObj) {
                if (item instanceof Map) {
                    Map<?, ?> interest = (Map<?, ?>) item;
                    String id = String.valueOf(interest.get("id") == null ? "" : interest.get("id")).trim();
                    if (id.matches("[0-9]+")) {
                        Map<String, Object> entry = new LinkedHashMap<String, Object>();
                        entry.put("id", id);
                        entry.put("name", String.valueOf(interest.get("name") == null ? "" : interest.get("name")));
                        interests.add(entry);
                    }
                }
            }
            if (!interests.isEmpty()) {
                Map<String, Object> flex = new LinkedHashMap<String, Object>();
                flex.put("interests", interests);
                targeting.put("flexible_spec", Arrays.asList(flex));
            }
        }
        targeting.put("targeting_automation", new LinkedHashMap<String, Object>() {{ put("advantage_audience", Integer.valueOf(0)); }});
        try { return mapper.writeValueAsString(targeting); }
        catch (Exception e) { return "{\"geo_locations\":{\"countries\":[\"MY\"]}}"; }
    }

    private static String text(Map<String, Object> body, String key) {
        return body == null || body.get(key) == null ? "" : String.valueOf(body.get(key)).trim();
    }

    static String destination(Map<String, Object> body) {
        String raw = text(body, "destination").toLowerCase(Locale.ROOT);
        if (Arrays.asList("whatsapp", "website", "page", "leadform").contains(raw)) return raw;
        return "WHATSAPP_MESSAGE".equals(ctaType(body == null ? null : body.get("cta"))) ? "whatsapp" : "website";
    }

    /** Plain-language validation per objective; null means OK to create paused. */
    static String validateWizard(Map<String, Object> body) {
        String validation = validateWizard(body);
        if (validation != null) throw new IllegalArgumentException(validation);
        String objective = objective(body == null ? null : body.get("objective"));
        boolean lifetime = "lifetime".equalsIgnoreCase(text(body, "budgetType"));
        String dest = destination(body);
        boolean existingPost = !text(body, "existingPostId").isEmpty();
        if (!existingPost && text(body, "adText").isEmpty()) return "Add ad text, or choose an existing post.";
        if ("whatsapp".equals(dest) && text(body, "whatsapp").replaceAll("[^0-9]", "").length() < 9) {
            return "Add a WhatsApp number with country code, for example +60 12-345 6789.";
        }
        if ("website".equals(dest) && !text(body, "link").matches("https?://.+")) {
            return "Add your website link starting with https://";
        }
        if ("leadform".equals(dest) && text(body, "leadFormId").isEmpty()) {
            return "Choose a lead form. If none is listed, create one in Meta first, then come back.";
        }
        if ("OUTCOME_SALES".equals(objective) && !"website".equals(dest) && !"whatsapp".equals(dest)) {
            return "Sales ads need a website or WhatsApp destination so people can buy or enquire.";
        }
        if ("OUTCOME_APP_PROMOTION".equals(objective) && !"website".equals(dest)) {
            return "App promotion needs your app store link as a website destination until your app is connected in Meta.";
        }
        if ("lifetime".equalsIgnoreCase(text(body, "budgetType")) && text(body, "endTime").isEmpty() && text(body, "adsetId").isEmpty()) {
            return "Lifetime budget needs an end date in the ad set schedule.";
        }
        Long cents = budgetCents(body == null ? null : body.get("dailyBudget"));
        if (cents == null && text(body, "campaignId").isEmpty()) return "Add a budget of at least RM1.";
        return null;
    }

    /** Targeting search (interests / places) through Meta, plain results. */
    public Map<String, Object> targetingSearch(Tenant tenant, String type, String query) {
        Map<String, Object> check = base(tenant);
        String token = String.valueOf(check.remove("_token"));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        List<Map<String, Object>> results = new ArrayList<Map<String, Object>>();
        out.put("results", results);
        if (check.containsKey("status") || query == null || query.trim().length() < 2) return out;
        boolean geo = "geo".equalsIgnoreCase(type);
        String path = "search?type=" + (geo ? "adgeolocation" : "adinterest")
                + "&q=" + enc(query.trim()) + (geo ? "&location_types=%5B%22country%22%2C%22region%22%2C%22city%22%5D&country_code=MY" : "")
                + "&limit=8";
        JsonNode data = graphGet(path, token).path("data");
        if (data.isArray()) {
            for (JsonNode node : data) {
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("id", node.path("id").asText(node.path("key").asText("")));
                row.put("key", node.path("key").asText(node.path("id").asText("")));
                row.put("name", node.path("name").asText(""));
                row.put("type", node.path("type").asText(geo ? "city" : "interest"));
                String region = node.path("region").asText("");
                String country = node.path("country_name").asText(node.path("country_code").asText(""));
                row.put("detail", (region + " " + country).trim());
                if (!String.valueOf(row.get("name")).isEmpty()) results.add(row);
            }
        }
        return out;
    }

    /** Existing Page posts the owner can promote as the ad creative. */
    public Map<String, Object> pagePosts(Tenant tenant) {
        return pageList(tenant, "posts?fields=id,message,created_time,permalink_url&limit=20", "posts");
    }

    /** Lead forms already created on the Page in Meta. */
    public Map<String, Object> leadForms(Tenant tenant) {
        return pageList(tenant, "leadgen_forms?fields=id,name,status&limit=20", "forms");
    }

    private Map<String, Object> pageList(Tenant tenant, String edge, String key) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        out.put(key, rows);
        CompanyChannel channel = facebook(tenant);
        if (channel == null || channel.getPageId() == null || channel.getPageId().trim().isEmpty()) return out;
        String token = channel.getPageAccessToken() != null && !channel.getPageAccessToken().trim().isEmpty()
                ? channel.getPageAccessToken().trim()
                : String.valueOf(channel.getAccessToken() == null ? "" : channel.getAccessToken()).trim();
        if (token.isEmpty()) return out;
        try {
            JsonNode data = graphGet(channel.getPageId().trim() + "/" + edge, token).path("data");
            if (data.isArray()) {
                for (JsonNode node : data) {
                    Map<String, Object> row = new LinkedHashMap<String, Object>();
                    row.put("id", node.path("id").asText(""));
                    row.put("name", node.path("name").asText(node.path("message").asText("")));
                    row.put("message", node.path("message").asText(""));
                    row.put("createdTime", node.path("created_time").asText(""));
                    row.put("permalink", node.path("permalink_url").asText(""));
                    row.put("status", node.path("status").asText(""));
                    if (!String.valueOf(row.get("id")).isEmpty()) rows.add(row);
                }
            }
        } catch (RuntimeException ignored) {
            // Honest empty list; wizard still works with typed creative.
        }
        return out;
    }

    /** Upload one ad image to the ad account; returns Meta image hash. */
    public Map<String, Object> uploadImage(Tenant tenant, String filename, String contentType, byte[] bytes) {
        return uploadImage(tenant, filename, contentType, bytes, null);
    }

    public Map<String, Object> uploadImage(Tenant tenant, String filename, String contentType, byte[] bytes, String requestedAccountId) {
        Map<String, Object> state = new LinkedHashMap<String, Object>();
        String token = requireWritable(tenant, state);
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Choose an image first.");
        if (bytes.length > 10 * 1024 * 1024) throw new IllegalArgumentException("Image is too large. Use an image under 10MB.");
        if (contentType == null || !contentType.startsWith("image/")) throw new IllegalArgumentException("Only image files can be used for ads.");
        String actId = adAccountId(tenant, token, requestedAccountId);
        final String safeName = filename == null || filename.trim().isEmpty() ? "ad-image.jpg" : filename.trim();
        ByteArrayResource resource = new ByteArrayResource(bytes) {
            @Override public String getFilename() { return safeName; }
        };
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<String, Object>();
        form.add("filename", resource);
        form.add("access_token", token);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        try {
            String response = http.postForObject(GRAPH + actId + "/adimages",
                    new HttpEntity<MultiValueMap<String, Object>>(form, headers), String.class);
            JsonNode images = mapper.readTree(response == null ? "{}" : response).path("images");
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            images.fields().forEachRemaining(entry -> {
                out.put("imageHash", entry.getValue().path("hash").asText(""));
                out.put("url", entry.getValue().path("url").asText(""));
            });
            if (String.valueOf(out.getOrDefault("imageHash", "")).isEmpty()) {
                throw new IllegalStateException("Image could not be uploaded. Please try another image.");
            }
            return out;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(describe(e), e);
        }
    }

    /**
     * Full Create ads wizard: campaign (new or existing) -> ad set (new or
     * existing) -> creative -> ad. Every level is created PAUSED; nothing
     * spends until the owner confirms activation later. Partial failures
     * report what was already created (paused) so nothing is hidden.
     */
    public Map<String, Object> createFull(Tenant tenant, Map<String, Object> body) {
        Map<String, Object> state = new LinkedHashMap<String, Object>();
        String token = requireWritable(tenant, state);
        CompanyChannel channel = facebook(tenant);
        String pageId = channel == null ? "" : String.valueOf(channel.getPageId() == null ? "" : channel.getPageId()).trim();
        if (pageId.isEmpty()) throw new IllegalStateException("Connect Facebook to manage ads here.");
        String actId = adAccountId(tenant, token, requestedAccount(body));
        String validation = validateWizard(body);
        if (validation != null) throw new IllegalArgumentException(validation);
        String objective = objective(body == null ? null : body.get("objective"));
        boolean lifetime = "lifetime".equalsIgnoreCase(text(body, "budgetType"));
        String campaignId = text(body, "campaignId");
        String adsetId = text(body, "adsetId");
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        try {
            boolean newCampaign = campaignId.isEmpty();
            if (newCampaign) {
                String name = text(body, "campaignName");
                if (name.isEmpty()) throw new IllegalArgumentException("Campaign name is required.");
                MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
                form.add("name", name);
                form.add("objective", objective);
                form.add("status", "PAUSED");
                form.add("special_ad_categories", "[]");
                Long cents = budgetCents(body.get("dailyBudget"));
                if (cents != null) form.add(lifetime ? "lifetime_budget" : "daily_budget", String.valueOf(cents));
                campaignId = graphPost(actId + "/campaigns", token, form).path("id").asText("");
                if (campaignId.isEmpty()) throw new IllegalStateException("Campaign could not be created.");
            }
            out.put("campaignId", campaignId);
            if (adsetId.isEmpty()) {
                String dest = destination(body);
                String destination = "whatsapp".equals(dest) ? "WHATSAPP"
                        : "leadform".equals(dest) ? "ON_AD"
                        : "page".equals(dest) ? "ON_POST" : "WEBSITE";
                MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
                String adsetName = text(body, "adsetName");
                form.add("name", adsetName.isEmpty() ? text(body, "campaignName") + " — ad set" : adsetName);
                form.add("campaign_id", campaignId);
                form.add("status", "PAUSED");
                form.add("billing_event", "IMPRESSIONS");
                form.add("optimization_goal", "leadform".equals(dest) ? "LEAD_GENERATION"
                        : "page".equals(dest) && "OUTCOME_AWARENESS".equals(objective) ? "REACH"
                        : optimizationGoal(objective, destination));
                form.add("bid_strategy", "LOWEST_COST_WITHOUT_CAP");
                form.add("destination_type", destination);
                form.add("targeting", targetingJson(body, mapper));
                if ("WHATSAPP".equals(destination) || "ON_AD".equals(destination) || "OUTCOME_LEADS".equals(objective)) {
                    form.add("promoted_object", "{\"page_id\":\"" + pageId + "\"}");
                }
                // Campaign budget (new campaign) already covers spend; ad-set
                // budget only when joining an existing campaign.
                if (!newCampaign) {
                    Long cents = budgetCents(body.get("dailyBudget"));
                    if (cents != null) form.add(lifetime ? "lifetime_budget" : "daily_budget", String.valueOf(cents));
                }
                Long start = scheduleEpoch(body == null ? null : body.get("startTime"));
                Long end = scheduleEpoch(body == null ? null : body.get("endTime"));
                if ((start != null && start.longValue() < 0) || (end != null && end.longValue() < 0)) {
                    throw new IllegalArgumentException("Schedule date/time is invalid.");
                }
                if (start != null && end != null && end.longValue() <= start.longValue()) {
                    throw new IllegalArgumentException("Schedule end must be after start.");
                }
                if (start != null) form.add("start_time", String.valueOf(start));
                if (end != null) form.add("end_time", String.valueOf(end));
                adsetId = graphPost(actId + "/adsets", token, form).path("id").asText("");
                if (adsetId.isEmpty()) throw new IllegalStateException("Ad set could not be created.");
            }
            out.put("adsetId", adsetId);
            String message = text(body, "adText");
            String headline = text(body, "headline");
            String dest = destination(body);
            String cta = "whatsapp".equals(dest) ? "WHATSAPP_MESSAGE"
                    : "leadform".equals(dest) ? "SIGN_UP"
                    : "page".equals(dest) ? "SEND_MESSAGE"
                    : ctaType(body == null ? null : body.get("cta"));
            String link = text(body, "link");
            if ("whatsapp".equals(dest)) {
                String number = text(body, "whatsapp").replaceAll("[^0-9]", "");
                if (!number.isEmpty()) link = "https://wa.me/" + number;
            } else if ("page".equals(dest)) {
                link = "https://www.facebook.com/" + pageId;
            } else if ("leadform".equals(dest) && link.isEmpty()) {
                link = "https://www.facebook.com/" + pageId;
            }
            String adName = text(body, "adName");
            if (adName.isEmpty()) adName = headline.isEmpty() ? text(body, "campaignName") : headline;
            if (adName.isEmpty()) adName = "New ad";
            MultiValueMap<String, String> creativeForm = new LinkedMultiValueMap<String, String>();
            creativeForm.add("name", adName);
            String existingPostId = text(body, "existingPostId");
            if (!existingPostId.isEmpty()) {
                creativeForm.add("object_story_id", existingPostId.contains("_") ? existingPostId : pageId + "_" + existingPostId);
            } else {
                Map<String, Object> linkData = new LinkedHashMap<String, Object>();
                linkData.put("message", message);
                linkData.put("link", link);
                if (!headline.isEmpty()) linkData.put("name", headline);
                String imageHash = text(body, "imageHash");
                if (!imageHash.isEmpty()) linkData.put("image_hash", imageHash);
                Map<String, Object> ctaValue = new LinkedHashMap<String, Object>();
                ctaValue.put("link", link);
                if ("leadform".equals(dest)) ctaValue.put("lead_gen_form_id", text(body, "leadFormId"));
                Map<String, Object> callToAction = new LinkedHashMap<String, Object>();
                callToAction.put("type", cta);
                callToAction.put("value", ctaValue);
                linkData.put("call_to_action", callToAction);
                Map<String, Object> story = new LinkedHashMap<String, Object>();
                story.put("page_id", pageId);
                story.put("link_data", linkData);
                creativeForm.add("object_story_spec", mapper.writeValueAsString(story));
            }
            String creativeId = graphPost(actId + "/adcreatives", token, creativeForm).path("id").asText("");
            if (creativeId.isEmpty()) throw new IllegalStateException("Ad creative could not be created.");
            out.put("creativeId", creativeId);
            MultiValueMap<String, String> adForm = new LinkedMultiValueMap<String, String>();
            adForm.add("name", adName);
            adForm.add("adset_id", adsetId);
            adForm.add("creative", "{\"creative_id\":\"" + creativeId + "\"}");
            adForm.add("status", "PAUSED");
            String adId = graphPost(actId + "/ads", token, adForm).path("id").asText("");
            if (adId.isEmpty()) throw new IllegalStateException("Ad could not be created.");
            out.put("adId", adId);
            out.put("status", "PAUSED");
            out.put("note", "Ad created paused. It will not spend until you confirm.");
            return out;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            String created = out.isEmpty() ? "" : " Already created paused: " + out.keySet() + ".";
            throw new IllegalStateException(describe(e) + created, e);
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

    private String adAccountId(Tenant tenant, String token, String requestedId) {
        JsonNode account = chooseAccount(listAdAccounts(token), requestedId, accountHints(tenant));
        if (account == null) {
            throw new IllegalStateException("Connect Facebook to manage ads here.");
        }
        return account.path("id").asText("");
    }

    private static String requestedAccount(Map<String, Object> body) {
        return body == null || body.get("accountId") == null ? "" : String.valueOf(body.get("accountId"));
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
        JsonNode created = graphPost(adAccountId(tenant, token, requestedAccount(body)) + "/campaigns", token, form);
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
        if ("adsets".equals(kind) && body != null && Boolean.TRUE.equals(body.get("updateAudience"))) {
            form.add("targeting", targetingJson(body, mapper));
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
