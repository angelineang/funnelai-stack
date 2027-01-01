package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.GeoCheck;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.GeoCheckRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Token-usage aggregation for the portal dashboard (Phase 1 measure).
 * Day boundaries are Asia/Kuala_Lumpur. Cost is an ESTIMATE from the
 * configurable per-provider price table (RM per 1k total tokens).
 */
@Service
public class TokenUsageService {

    public static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");

    private final ChatLogRepository chatLogRepository;
    private final AppProperties appProperties;
    private final RerankService rerankService;
    private GeoCheckRepository geoCheckRepository;

    public TokenUsageService(ChatLogRepository chatLogRepository, AppProperties appProperties,
                             RerankService rerankService) {
        this.chatLogRepository = chatLogRepository;
        this.appProperties = appProperties;
        this.rerankService = rerankService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setGeoCheckRepository(GeoCheckRepository geoCheckRepository) {
        this.geoCheckRepository = geoCheckRepository;
    }

    public Map<String, Object> usage(Tenant tenant, int days) {
        int window = Math.max(1, Math.min(days, 90));
        LocalDate today = LocalDate.now(KL);
        // Include 7 prior days for the spike baseline even on short windows.
        LocalDate from = today.minusDays(Math.max(window, 8) - 1L);
        Instant start = from.atStartOfDay(KL).toInstant();
        Instant end = today.plusDays(1).atStartOfDay(KL).toInstant();
        List<ChatLog> rows = chatLogRepository
                .findByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                        tenant.getId(), start, end);
        Map<String, Object> out = summarize(rows, today, window, appProperties.getTokenUsage());
        out.put("rerankStatus", rerankStatusView(rerankService));
        out.put("geoSearch", geoSearchView(tenant, window));
        return out;
    }

    /** Pure aggregation, unit-tested. Rows outside [today-window+1, today] only feed the baseline. */
    public static Map<String, Object> summarize(List<ChatLog> rows, LocalDate today, int window,
                                                AppProperties.TokenUsage prices) {
        LocalDate windowStart = today.minusDays(window - 1L);
        Map<String, Agg> byIntent = new LinkedHashMap<String, Agg>();
        Map<String, Agg> byModel = new LinkedHashMap<String, Agg>();
        Map<String, Agg> byKeySource = new LinkedHashMap<String, Agg>();
        Agg total = new Agg();
        Agg todayAgg = new Agg();
        double priorTokensPerReplySum = 0;
        int priorDays = 0;
        double priorCostSum = 0;

        Map<LocalDate, Agg> allDays = new TreeMap<LocalDate, Agg>();
        if (rows != null) {
            for (ChatLog row : rows) {
                if (row == null || row.getCreatedAt() == null || !isReply(row)) {
                    continue;
                }
                LocalDate day = row.getCreatedAt().atZone(KL).toLocalDate();
                if (day.isAfter(today)) {
                    continue;
                }
                Agg dayAgg = allDays.get(day);
                if (dayAgg == null) {
                    dayAgg = new Agg();
                    allDays.put(day, dayAgg);
                }
                add(dayAgg, row, prices);
                if (!day.isBefore(windowStart)) {
                    add(total, row, prices);
                    add(bucket(byIntent, intentOf(row)), row, prices);
                    add(bucket(byModel, modelOf(row)), row, prices);
                    add(bucket(byKeySource, keySourceOf(row)), row, prices);
                }
                if (day.equals(today)) {
                    add(todayAgg, row, prices);
                }
            }
        }
        for (int i = 1; i <= 7; i++) {
            Agg prior = allDays.get(today.minusDays(i));
            if (prior != null && prior.replies > 0) {
                priorTokensPerReplySum += prior.tokensPerReply();
                priorCostSum += prior.costRm;
                priorDays++;
            }
        }

        List<Map<String, Object>> daily = new ArrayList<Map<String, Object>>();
        for (int i = window - 1; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            Agg agg = allDays.get(day);
            Map<String, Object> point = new LinkedHashMap<String, Object>();
            point.put("date", day.toString());
            point.put("tokens", agg == null ? 0L : agg.tokens);
            point.put("replies", agg == null ? 0 : agg.replies);
            point.put("tokensPerReply", agg == null ? 0d : round1(agg.tokensPerReply()));
            point.put("estimatedCostRm", agg == null ? 0d : round4(agg.costRm));
            point.put("rerankCalls", agg == null ? 0L : agg.rerankCalls);
            point.put("rerankEstimatedTokens", agg == null ? 0L : agg.rerankEstimatedTokens);
            daily.add(point);
        }

        double baselineTpr = priorDays == 0 ? 0 : priorTokensPerReplySum / priorDays;
        double baselineCost = priorDays == 0 ? 0 : priorCostSum / priorDays;
        double threshold = prices == null ? 0.30d : prices.getAlertThreshold();
        boolean alert = priorDays >= 2 && todayAgg.replies >= 3
                && ((baselineTpr > 0 && todayAgg.tokensPerReply() > baselineTpr * (1 + threshold))
                || (baselineCost > 0 && todayAgg.costRm > baselineCost * (1 + threshold)));

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("days", window);
        out.put("timezone", "Asia/Kuala_Lumpur");
        out.put("today", view(todayAgg));
        out.put("total", view(total));
        out.put("daily", daily);
        out.put("byIntent", views(byIntent));
        out.put("byModel", views(byModel));
        out.put("byKeySource", views(byKeySource));
        out.put("baselineTokensPerReply", round1(baselineTpr));
        out.put("baselineDailyCostRm", round4(baselineCost));
        out.put("alert", alert);
        out.put("alertThresholdPercent", Math.round(threshold * 100));
        out.put("costIsEstimate", true);
        // Auxiliary rerank split: estimated, excluded from tokens/cost above.
        out.put("rerank", rerankView(total));
        out.put("rerankToday", rerankView(todayAgg));
        // Stage B context budget: estimated prompt buckets per reply.
        out.put("contextBudget", contextBudgetView(total));
        out.put("contextBudgetToday", contextBudgetView(todayAgg));
        out.put("pricePer1kRm", prices == null ? new LinkedHashMap<String, Double>() : prices.getPricePer1kRm());
        return out;
    }

    /**
     * You.com GEO search metering for the window, kept separate from LLM
     * tokens/cost like rerank: calls, estimated evidence tokens, estimated
     * RM cost. Weekly-cached queries make no call and cost nothing.
     */
    Map<String, Object> geoSearchView(Tenant tenant, int window) {
        List<GeoCheck> rows = new ArrayList<GeoCheck>();
        if (geoCheckRepository != null && tenant != null && tenant.getId() != null) {
            LocalDate today = LocalDate.now(KL);
            Instant start = today.minusDays(window - 1L).atStartOfDay(KL).toInstant();
            Instant end = today.plusDays(1).atStartOfDay(KL).toInstant();
            try {
                rows = geoCheckRepository
                        .findByTenantIdAndEngineAndCheckedAtGreaterThanEqualAndCheckedAtLessThan(
                                tenant.getId(), "YOUCOM", start, end);
            } catch (RuntimeException ignored) {
                rows = new ArrayList<GeoCheck>();
            }
        }
        return geoSearchSummary(rows);
    }

    static Map<String, Object> geoSearchSummary(List<GeoCheck> rows) {
        int calls = 0;
        long estTokens = 0;
        double costRm = 0;
        int mentioned = 0;
        int cited = 0;
        if (rows != null) {
            for (GeoCheck row : rows) {
                if (row == null || Boolean.TRUE.equals(row.getCached())) {
                    continue;
                }
                calls++;
                estTokens += row.getTokens() == null ? 0 : Math.max(0, row.getTokens());
                costRm += row.getCostRm() == null ? 0 : Math.max(0, row.getCostRm());
                if (row.isMentioned()) mentioned++;
                if (row.isCited()) cited++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("provider", "you.com");
        out.put("calls", calls);
        out.put("estimatedTokens", estTokens);
        out.put("estimatedCostRm", round4(costRm));
        out.put("mentioned", mentioned);
        out.put("cited", cited);
        out.put("estimated", true);
        out.put("note", "You.com GEO search calls (weekly cache per query); excluded from LLM tokens/cost above.");
        return out;
    }

    static boolean isReply(ChatLog row) {
        return row.getAnswer() != null && !row.getAnswer().trim().isEmpty();
    }

    static String intentOf(ChatLog row) {
        if (row.getIntent() != null && !row.getIntent().trim().isEmpty()) {
            return row.getIntent().trim();
        }
        return ReplyIntent.classify(row.getQuestion());
    }

    /** PLATFORM = Smart Routing credits, BYOK = tenant's own keys, unknown = pre-split rows. */
    static String keySourceOf(ChatLog row) {
        String source = row.getKeySource();
        if (source != null && !source.trim().isEmpty()) {
            return source.trim().toUpperCase();
        }
        return row.getTokensUsed() > 0 ? "unknown" : "none";
    }

    static String modelOf(ChatLog row) {
        if (row.isCacheHit()) {
            return "cache";
        }
        if (row.isDeterministic() || (row.getTokensUsed() == 0
                && (row.getReplyModel() == null || row.getReplyModel().trim().isEmpty()))) {
            return "deterministic";
        }
        String model = row.getReplyModel();
        return model == null || model.trim().isEmpty() ? "unknown" : model.trim().toLowerCase();
    }

    private static Agg bucket(Map<String, Agg> map, String key) {
        Agg agg = map.get(key);
        if (agg == null) {
            agg = new Agg();
            map.put(key, agg);
        }
        return agg;
    }

    private static void add(Agg agg, ChatLog row, AppProperties.TokenUsage prices) {
        agg.replies++;
        agg.tokens += Math.max(0, row.getTokensUsed());
        if (row.isCacheHit()) {
            agg.cacheHits++;
        }
        boolean deterministic = row.isDeterministic()
                || "deterministic".equals(row.getOutcome())
                || (row.getTokensUsed() == 0 && !row.isCacheHit()
                && (row.getReplyModel() == null || row.getReplyModel().trim().isEmpty()));
        if (deterministic) {
            agg.deterministic++;
        }
        if (row.getTokensUsed() > 0 && !row.isCacheHit()) {
            agg.llmReplies++;
        }
        if (isSavedReply(row, deterministic)) {
            agg.savedReplies++;
        }
        if ("clarify".equals(row.getOutcome())) {
            agg.clarify++;
        }
        if ("handover".equals(row.getOutcome())) {
            agg.handover++;
        }
        if (row.isLowConfidence()) {
            agg.lowConfidence++;
        }
        double price = prices == null ? 0.01d : prices.priceFor(modelOf(row));
        agg.costRm += Math.max(0, row.getTokensUsed()) / 1000.0d * price;
        // Auxiliary rerank: aggregated separately, never added to LLM tokens or cost.
        agg.rerankCalls += Math.max(0, row.getRerankCalls());
        agg.rerankFailures += Math.max(0, row.getRerankFailures());
        agg.rerankDocuments += Math.max(0, row.getRerankDocuments());
        agg.rerankEstimatedTokens += Math.max(0, row.getRerankEstimatedTokens());
        agg.rerankLatencyMs += Math.max(0, row.getRerankLatencyMs());
        if (row.getRerankCalls() > 0) {
            agg.repliesWithRerank++;
        }
        addContextBudget(agg, row.getContextBudget());
    }

    /** Parses the Stage B budget record stored on the chat row; ignores old/malformed rows. */
    private static void addContextBudget(Agg agg, String summary) {
        if (summary == null || summary.trim().isEmpty()) {
            return;
        }
        boolean seen = false;
        for (String part : summary.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            long value;
            try {
                value = Long.parseLong(part.substring(eq + 1).trim());
            } catch (NumberFormatException ex) {
                continue;
            }
            String key = part.substring(0, eq).trim();
            if ("system".equals(key)) {
                agg.budgetSystemTokens += value;
                seen = true;
            } else if ("rules".equals(key)) {
                agg.budgetRulesTokens += value;
            } else if ("evidence".equals(key)) {
                agg.budgetEvidenceTokens += value;
            } else if ("packed".equals(key)) {
                agg.budgetPackedPassages += value;
            } else if ("dropped".equals(key)) {
                agg.budgetDroppedPassages += value;
            } else if ("rulesTrimmed".equals(key) && value > 0) {
                agg.budgetRulesTrimmed++;
            }
        }
        if (seen) {
            agg.budgetReplies++;
        }
    }

    private static Map<String, Object> contextBudgetView(Agg agg) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("replies", agg.budgetReplies);
        out.put("avgSystemTokens", avg(agg.budgetSystemTokens, agg.budgetReplies));
        out.put("avgRulesHistoryTokens", avg(agg.budgetRulesTokens, agg.budgetReplies));
        out.put("avgEvidenceTokens", avg(agg.budgetEvidenceTokens, agg.budgetReplies));
        out.put("packedPassages", agg.budgetPackedPassages);
        out.put("droppedPassages", agg.budgetDroppedPassages);
        out.put("rulesTrimmedReplies", agg.budgetRulesTrimmed);
        out.put("estimated", true);
        return out;
    }

    private static long avg(long total, int count) {
        return count == 0 ? 0L : Math.round((double) total / (double) count);
    }

    /**
     * Replies that avoided an LLM call through cache or a deterministic
     * template (greeting/hours/location/stamp/price quote). Handover and
     * clarify turns are excluded: they are workflow states, not saved answers.
     */
    static boolean isSavedReply(ChatLog row, boolean deterministic) {
        if (row.isCacheHit()) {
            return true;
        }
        if (!deterministic || row.getTokensUsed() != 0) {
            return false;
        }
        String outcome = row.getOutcome() == null ? "" : row.getOutcome().trim();
        if ("handover".equals(outcome) || "clarify".equals(outcome) || "system".equals(outcome)) {
            return false;
        }
        return "deterministic".equals(outcome) || "greeting".equals(outcome)
                || outcome.isEmpty();
    }

    /**
     * Estimated tokens avoided by cache/deterministic replies, using this
     * window's average tokens per actual LLM reply. When the window has no
     * LLM reply yet, 900 tokens/reply is the labelled fallback baseline.
     */
    static long estimatedSavedTokens(Agg agg) {
        if (agg == null || agg.savedReplies == 0) {
            return 0L;
        }
        double perLlmReply = agg.llmReplies > 0
                ? (double) agg.tokens / (double) agg.llmReplies : 900.0d;
        return Math.round(perLlmReply * agg.savedReplies);
    }

    static double estimatedSavedCostRm(Agg agg) {
        long savedTokens = estimatedSavedTokens(agg);
        if (savedTokens == 0) {
            return 0d;
        }
        double rmPerToken = agg.tokens > 0 && agg.costRm > 0
                ? agg.costRm / (double) agg.tokens : 0.01d / 1000.0d;
        return round4(savedTokens * rmPerToken);
    }

    /**
     * Rerank observability for the portal: whether rerank is actually configured,
     * so a 0-call window reads as "nothing triggered it" instead of "broken".
     * Provider/model names only, never keys. Metering columns landed 2026-12-27;
     * older reply rows carry 0.
     */
    static Map<String, Object> rerankStatusView(RerankService rerankService) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("enabled", rerankService != null && rerankService.enabled());
        out.put("provider", rerankService == null ? "" : rerankService.providerName());
        out.put("model", rerankService == null ? "" : rerankService.resolvedModel());
        out.put("meteringSince", "2026-12-27");
        return out;
    }

    private static Map<String, Object> rerankView(Agg agg) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("calls", agg.rerankCalls);
        out.put("failures", agg.rerankFailures);
        out.put("documentsRanked", agg.rerankDocuments);
        out.put("estimatedTokens", agg.rerankEstimatedTokens);
        out.put("averageLatencyMs", agg.rerankCalls == 0 ? 0L
                : Math.round((double) agg.rerankLatencyMs / agg.rerankCalls));
        out.put("repliesWithRerank", agg.repliesWithRerank);
        out.put("repliesWithRerankPercent", percent(agg.repliesWithRerank, agg.replies));
        out.put("estimated", true);
        return out;
    }

    private static Map<String, Object> view(Agg agg) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("replies", agg.replies);
        out.put("tokens", agg.tokens);
        out.put("tokensPerReply", round1(agg.tokensPerReply()));
        out.put("cacheHitPercent", percent(agg.cacheHits, agg.replies));
        out.put("deterministicPercent", percent(agg.deterministic, agg.replies));
        out.put("clarifyPercent", percent(agg.clarify, agg.replies));
        out.put("handoverPercent", percent(agg.handover, agg.replies));
        out.put("lowConfidencePercent", percent(agg.lowConfidence, agg.replies));
        out.put("estimatedCostRm", round4(agg.costRm));
        out.put("savedReplies", agg.savedReplies);
        out.put("estimatedSavedTokens", estimatedSavedTokens(agg));
        out.put("estimatedSavedCostRm", estimatedSavedCostRm(agg));
        out.put("savedIsEstimate", true);
        out.put("rerankCalls", agg.rerankCalls);
        out.put("rerankEstimatedTokens", agg.rerankEstimatedTokens);
        out.put("rerankAverageLatencyMs", agg.rerankCalls == 0 ? 0L
                : Math.round((double) agg.rerankLatencyMs / agg.rerankCalls));
        return out;
    }

    private static List<Map<String, Object>> views(Map<String, Agg> map) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, Agg> e : map.entrySet()) {
            Map<String, Object> row = view(e.getValue());
            row.put("key", e.getKey());
            out.add(row);
        }
        out.sort((a, b) -> Long.compare(((Number) b.get("tokens")).longValue(),
                ((Number) a.get("tokens")).longValue()));
        return out;
    }

    private static double percent(int part, int whole) {
        return whole == 0 ? 0d : Math.round(part * 1000.0d / whole) / 10.0d;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0d) / 10.0d;
    }

    private static double round4(double v) {
        return Math.round(v * 10000.0d) / 10000.0d;
    }

    static class Agg {
        int replies;
        long tokens;
        int cacheHits;
        int deterministic;
        int savedReplies;
        int llmReplies;
        int clarify;
        int handover;
        int lowConfidence;
        double costRm;
        long rerankCalls;
        long rerankFailures;
        long rerankDocuments;
        long rerankEstimatedTokens;
        long rerankLatencyMs;
        int repliesWithRerank;
        int budgetReplies;
        long budgetSystemTokens;
        long budgetRulesTokens;
        long budgetEvidenceTokens;
        long budgetPackedPassages;
        long budgetDroppedPassages;
        int budgetRulesTrimmed;

        double tokensPerReply() {
            return replies == 0 ? 0 : (double) tokens / replies;
        }
    }
}
