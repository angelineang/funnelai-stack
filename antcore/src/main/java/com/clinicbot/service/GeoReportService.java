package com.clinicbot.service;

import com.clinicbot.domain.GeoCheck;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.GeoCheckRepository;
import com.clinicbot.repository.KnowledgeDocumentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * GEO (Generative Engine Optimization) report: how visible this business is in
 * AI answers (ChatGPT / Gemini / Perplexity). Data is staff-recorded manual /
 * CSV checks plus AUTO checks Antcore ran against the engine APIs — no score
 * is shown until real checks exist, and nothing is invented.
 */
@Service
public class GeoReportService {

    public static final List<String> ENGINES = Arrays.asList("CHATGPT", "GEMINI", "PERPLEXITY", "YOUCOM", "OTHER");

    private final GeoCheckRepository geoCheckRepository;
    private final KnowledgeDocumentRepository knowledgeDocumentRepository;
    private GeoAutoCheckService geoAutoCheckService;

    public GeoReportService(GeoCheckRepository geoCheckRepository,
                            KnowledgeDocumentRepository knowledgeDocumentRepository) {
        this.geoCheckRepository = geoCheckRepository;
        this.knowledgeDocumentRepository = knowledgeDocumentRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setGeoAutoCheckService(GeoAutoCheckService geoAutoCheckService) {
        this.geoAutoCheckService = geoAutoCheckService;
    }

    public Map<String, Object> report(Tenant tenant) {
        List<GeoCheck> checks = geoCheckRepository.findByTenantIdOrderByCheckedAtDesc(tenant.getId());
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("engines", ENGINES);
        out.put("totalChecks", checks.size());
        out.put("hasData", !checks.isEmpty());

        int mentioned = 0;
        int cited = 0;
        int top3 = 0;
        int autoChecks = 0;
        int manualChecks = 0;
        Map<String, int[]> trendByWeekEngine = new LinkedHashMap<String, int[]>();
        Set<String> queries = new LinkedHashSet<String>();
        Map<String, int[]> byEngine = new LinkedHashMap<String, int[]>();
        for (String engine : ENGINES) {
            byEngine.put(engine, new int[]{0, 0, 0});
        }
        Map<String, int[]> byQuery = new LinkedHashMap<String, int[]>();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (GeoCheck check : checks) {
            queries.add(check.getQuery());
            String engine = normalizeEngine(check.getEngine());
            int[] engineCounts = byEngine.get(engine);
            if (engineCounts == null) {
                engineCounts = new int[]{0, 0, 0};
                byEngine.put(engine, engineCounts);
            }
            engineCounts[0]++;
            int[] queryCounts = byQuery.get(check.getQuery());
            if (queryCounts == null) {
                queryCounts = new int[]{0, 0, 0};
                byQuery.put(check.getQuery(), queryCounts);
            }
            queryCounts[0]++;
            if (check.isMentioned()) {
                mentioned++;
                engineCounts[1]++;
                queryCounts[1]++;
                if (check.getPosition() != null && check.getPosition() >= 1 && check.getPosition() <= 3) {
                    top3++;
                }
            }
            if (check.isCited()) {
                cited++;
                engineCounts[2]++;
                queryCounts[2]++;
            }
            if ("AUTO".equals(check.getSource())) {
                autoChecks++;
            } else {
                manualChecks++;
            }
            if (check.getCheckedAt() != null) {
                java.time.LocalDate day = check.getCheckedAt()
                        .atZone(java.time.ZoneId.of("Asia/Kuala_Lumpur")).toLocalDate();
                java.time.LocalDate week = day.minusDays(day.getDayOfWeek().getValue() - 1L);
                String key = week + "|" + normalizeEngine(check.getEngine());
                int[] trend = trendByWeekEngine.get(key);
                if (trend == null) {
                    trend = new int[]{0, 0};
                    trendByWeekEngine.put(key, trend);
                }
                trend[0]++;
                if (check.isMentioned()) {
                    trend[1]++;
                }
            }
            if (rows.size() < 100) {
                rows.add(row(check));
            }
        }

        if (checks.isEmpty()) {
            out.put("visibilityScore", null);
            out.put("mentionRate", null);
            out.put("citationRate", null);
        } else {
            double mentionRate = mentioned * 100.0 / checks.size();
            double citationRate = cited * 100.0 / checks.size();
            double top3Rate = top3 * 100.0 / checks.size();
            // Mention is the main signal, citation proves a source link, top-3 is a bonus.
            long score = Math.round(mentionRate * 0.6 + citationRate * 0.3 + top3Rate * 0.1);
            out.put("visibilityScore", score);
            out.put("mentionRate", Math.round(mentionRate));
            out.put("citationRate", Math.round(citationRate));
        }
        out.put("mentioned", mentioned);
        out.put("cited", cited);
        int currentQueries = geoAutoCheckService != null
                ? geoAutoCheckService.queries(tenant).size()
                : GeoAutoCheckService.parseQueries(tenant.getGeoQueries()).size();
        out.put("trackedQueries", currentQueries);
        out.put("historicalQueries", queries.size());

        List<Map<String, Object>> engineRows = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, int[]> entry : byEngine.entrySet()) {
            if (entry.getValue()[0] == 0) continue;
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("engine", entry.getKey());
            row.put("checks", entry.getValue()[0]);
            row.put("mentioned", entry.getValue()[1]);
            row.put("cited", entry.getValue()[2]);
            engineRows.add(row);
        }
        out.put("byEngine", engineRows);

        List<Map<String, Object>> queryRows = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, int[]> entry : byQuery.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("query", entry.getKey());
            row.put("checks", entry.getValue()[0]);
            row.put("mentioned", entry.getValue()[1]);
            row.put("cited", entry.getValue()[2]);
            queryRows.add(row);
        }
        out.put("byQuery", queryRows);
        out.put("checks", rows);
        out.put("autoChecks", autoChecks);
        out.put("manualChecks", manualChecks);

        List<Map<String, Object>> trendRows = new ArrayList<Map<String, Object>>();
        List<String> trendKeys = new ArrayList<String>(trendByWeekEngine.keySet());
        java.util.Collections.sort(trendKeys);
        for (String key : trendKeys) {
            int[] trend = trendByWeekEngine.get(key);
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("week", key.split("\\|")[0]);
            row.put("engine", key.split("\\|")[1]);
            row.put("checks", trend[0]);
            row.put("mentioned", trend[1]);
            row.put("mentionRate", trend[0] == 0 ? 0 : Math.round(trend[1] * 100.0 / trend[0]));
            trendRows.add(row);
        }
        if (trendRows.size() > 36) {
            trendRows = trendRows.subList(trendRows.size() - 36, trendRows.size());
        }
        out.put("trend", trendRows);
        out.put("youCom", youComSection(checks));
        out.put("auto", autoSection(tenant));
        out.put("readiness", readiness(tenant));
        out.put("recommendations", recommendations(tenant, checks, mentioned, cited));
        out.put("note", "Auto checks query the ChatGPT/Gemini/Perplexity APIs and You.com Malaysia search with your tracked queries "
                + "(model + date shown; API answers can differ from the consumer apps). "
                + "Manual checks remain the ground truth. Antcore never invents mentions.");
        return out;
    }

    /** You.com search evidence summary: rank/citation/competitors/cost, real rows only. */
    static Map<String, Object> youComSection(List<GeoCheck> checks) {
        int total = 0;
        int mentioned = 0;
        int cited = 0;
        Integer bestRank = null;
        double costRm = 0;
        Map<String, int[]> competitors = new LinkedHashMap<String, int[]>();
        for (GeoCheck check : checks) {
            if (!"YOUCOM".equals(normalizeEngine(check.getEngine()))) {
                continue;
            }
            total++;
            if (check.isMentioned()) mentioned++;
            if (check.isCited()) cited++;
            if (check.getPosition() != null && (bestRank == null || check.getPosition() < bestRank)) {
                bestRank = check.getPosition();
            }
            if (check.getCostRm() != null) costRm += check.getCostRm();
            if (check.getCompetitors() != null) {
                for (String part : check.getCompetitors().split(",")) {
                    int colon = part.indexOf(':');
                    if (colon <= 0) continue;
                    String domain = part.substring(colon + 1).trim();
                    int rank;
                    try {
                        rank = Integer.parseInt(part.substring(0, colon).trim());
                    } catch (NumberFormatException e) {
                        continue;
                    }
                    int[] agg = competitors.get(domain);
                    if (agg == null) {
                        agg = new int[]{0, rank};
                        competitors.put(domain, agg);
                    }
                    agg[0]++;
                    agg[1] = Math.min(agg[1], rank);
                }
            }
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, int[]> e : competitors.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("domain", e.getKey());
            row.put("appearances", e.getValue()[0]);
            row.put("bestRank", e.getValue()[1]);
            rows.add(row);
        }
        rows.sort((a, b) -> Integer.compare((Integer) b.get("appearances"), (Integer) a.get("appearances")));
        if (rows.size() > 8) {
            rows = rows.subList(0, 8);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("checks", total);
        out.put("mentioned", mentioned);
        out.put("cited", cited);
        out.put("bestRank", bestRank);
        out.put("competitors", rows);
        out.put("estCostRm", Math.round(costRm * 10000.0) / 10000.0);
        return out;
    }

    static String topCompetitors(List<GeoCheck> checks) {
        Object rows = youComSection(checks).get("competitors");
        if (!(rows instanceof List) || ((List<?>) rows).isEmpty()) {
            return null;
        }
        List<String> names = new ArrayList<String>();
        for (Object item : (List<?>) rows) {
            if (names.size() >= 5) break;
            Map<?, ?> row = (Map<?, ?>) item;
            names.add(row.get("domain") + " (best rank " + row.get("bestRank") + ")");
        }
        return String.join(", ", names);
    }

    private Map<String, Object> autoSection(Tenant tenant) {
        Map<String, Object> auto = new LinkedHashMap<String, Object>();
        if (geoAutoCheckService == null) {
            auto.put("available", false);
            return auto;
        }
        auto.put("available", true);
        auto.put("queries", geoAutoCheckService.queries(tenant));
        auto.put("queriesCustomised", geoAutoCheckService.queriesCustomised(tenant));
        auto.put("maxQueries", GeoAutoCheckService.MAX_QUERIES);
        auto.put("engines", geoAutoCheckService.engineStatus(tenant));
        auto.put("estimate", geoAutoCheckService.estimate(tenant));
        auto.put("autoEnabled", Boolean.TRUE.equals(tenant.getGeoAutoEnabled()));
        auto.put("queriesSavedAt", tenant.getGeoQueriesSavedAt() == null ? null
                : tenant.getGeoQueriesSavedAt().toString());
        auto.put("lastAutoRunAt", tenant.getGeoLastAutoRunAt() == null ? null : tenant.getGeoLastAutoRunAt().toString());
        auto.put("lastAutoError", tenant.getGeoLastAutoError());
        auto.put("run", geoAutoCheckService.runStatus(tenant));
        return auto;
    }

    /** Entity/FAQ/schema readiness from real tenant data only. */
    private List<Map<String, Object>> readiness(Tenant tenant) {
        long knowledgeDocs = 0;
        try {
            knowledgeDocs = knowledgeDocumentRepository.countByTenantId(tenant.getId());
        } catch (RuntimeException ignored) {
            knowledgeDocs = 0;
        }
        List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
        items.add(readinessItem("entityName", notBlank(tenant.getName()),
                "Business name is set, so AI engines can match your entity.",
                "Set the business name exactly as customers search for it."));
        items.add(readinessItem("industry", notBlank(tenant.getIndustryTemplate()),
                "Industry is set, so category queries can match you.",
                "Pick an industry template so AI engines know your category."));
        items.add(readinessItem("knowledge", knowledgeDocs > 0,
                knowledgeDocs + " knowledge document(s) trained — FAQ/pricing facts AI can cite.",
                "Train the bot with FAQ, pricing and location facts AI engines can cite."));
        items.add(readinessItem("persona", notBlank(tenant.getPersonaPrompt()) || notBlank(tenant.getBrandVoice()),
                "Brand voice/persona is described.",
                "Describe who you serve, where, and what makes you different (brand voice)."));
        items.add(readinessItem("schema", false,
                "",
                "Add LocalBusiness + FAQPage schema (JSON-LD) to your website so AI engines read your facts directly."));
        return items;
    }

    private Map<String, Object> readinessItem(String key, boolean ok, String okText, String fixText) {
        Map<String, Object> item = new LinkedHashMap<String, Object>();
        item.put("key", key);
        item.put("ok", ok);
        item.put("detail", ok ? okText : fixText);
        return item;
    }

    private List<String> recommendations(Tenant tenant, List<GeoCheck> checks, int mentioned, int cited) {
        List<String> out = new ArrayList<String>();
        if (checks.isEmpty()) {
            out.add("Record your first checks: ask ChatGPT, Gemini and Perplexity your top 5 customer questions "
                    + "(e.g. \"best " + industryLabel(tenant) + " near me\") and log mentioned/cited here.");
            out.add("Publish clear FAQ, pricing and location pages — AI engines cite pages that answer directly.");
            out.add("Add LocalBusiness + FAQPage schema to your website and keep Google Business Profile updated.");
            return out;
        }
        if (mentioned == 0) {
            out.add("Not mentioned yet: publish comparison/FAQ content answering the tracked queries, "
                    + "and get listed on directories/review sites AI engines cite.");
        } else if (cited == 0) {
            out.add("Mentioned but never cited: add citable facts (prices, hours, location, FAQ schema) "
                    + "on pages AI engines can link to.");
        } else {
            out.add("You are mentioned and cited — expand tracked queries to competitors and nearby areas, "
                    + "and re-check monthly to watch the trend.");
        }
        String competitors = topCompetitors(checks);
        if (competitors != null) {
            out.add("You.com Malaysia search ranks these competitors for your tracked queries: " + competitors
                    + ". Publish FAQ/pricing/location pages that answer those queries better, "
                    + "and keep your Google Business Profile and Search Console pages aligned with the same queries.");
        }
        out.add("Ask happy customers for Google reviews; review count and rating feed AI recommendations.");
        out.add("Keep name, address and phone identical everywhere (website, Google, Facebook, directories).");
        return out;
    }

    private String industryLabel(Tenant tenant) {
        return notBlank(tenant.getIndustryTemplate())
                ? tenant.getIndustryTemplate().replace('_', ' ').toLowerCase(Locale.ROOT)
                : "business";
    }

    @Transactional
    public GeoCheck addCheck(Tenant tenant, Map<String, Object> body) {
        GeoCheck check = new GeoCheck();
        check.setTenantId(tenant.getId());
        check.setEngine(normalizeEngine(text(body.get("engine"))));
        String query = text(body.get("query"));
        if (query == null || query.trim().isEmpty()) {
            throw new IllegalArgumentException("Query is required.");
        }
        check.setQuery(query.trim());
        check.setMentioned(truthy(body.get("mentioned")));
        check.setCited(truthy(body.get("cited")));
        check.setPosition(position(body.get("position")));
        check.setSourceUrl(blankToNull(text(body.get("sourceUrl"))));
        check.setNote(blankToNull(text(body.get("note"))));
        check.setSource("MANUAL");
        check.setCheckedAt(Instant.now());
        return geoCheckRepository.save(check);
    }

    /**
     * CSV import, one check per line: engine,query,mentioned,cited,position,sourceUrl
     * Header line optional. Returns imported/skipped counts; bad lines are skipped, not faked.
     */
    @Transactional
    public Map<String, Object> importCsv(Tenant tenant, String csv) {
        int imported = 0;
        int skipped = 0;
        if (csv != null) {
            for (String rawLine : csv.split("\\r?\\n")) {
                String line = rawLine.trim();
                if (line.isEmpty()) {
                    continue;
                }
                String[] parts = line.split(",", -1);
                if (parts.length < 3 || "engine".equalsIgnoreCase(parts[0].trim())) {
                    if (!"engine".equalsIgnoreCase(parts[0].trim())) {
                        skipped++;
                    }
                    continue;
                }
                String query = parts[1].trim();
                if (query.isEmpty()) {
                    skipped++;
                    continue;
                }
                GeoCheck check = new GeoCheck();
                check.setTenantId(tenant.getId());
                check.setEngine(normalizeEngine(parts[0]));
                check.setQuery(query);
                check.setMentioned(truthy(parts[2]));
                check.setCited(parts.length > 3 && truthy(parts[3]));
                check.setPosition(parts.length > 4 ? position(parts[4]) : null);
                check.setSourceUrl(parts.length > 5 ? blankToNull(parts[5].trim()) : null);
                check.setSource("CSV");
                check.setCheckedAt(Instant.now());
                geoCheckRepository.save(check);
                imported++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("imported", imported);
        out.put("skipped", skipped);
        return out;
    }

    public Map<String, Object> row(GeoCheck check) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", check.getId());
        row.put("engine", normalizeEngine(check.getEngine()));
        row.put("query", check.getQuery());
        row.put("mentioned", check.isMentioned());
        row.put("cited", check.isCited());
        row.put("position", check.getPosition());
        row.put("sourceUrl", check.getSourceUrl());
        row.put("note", check.getNote());
        row.put("source", check.getSource() == null ? "MANUAL" : check.getSource());
        row.put("model", check.getModel());
        row.put("excerpt", check.getExcerpt());
        row.put("tokens", check.getTokens());
        row.put("competitors", check.getCompetitors());
        row.put("costRm", check.getCostRm());
        row.put("cached", Boolean.TRUE.equals(check.getCached()));
        row.put("checkedAt", check.getCheckedAt() == null ? null : check.getCheckedAt().toString());
        return row;
    }

    static String normalizeEngine(String raw) {
        if (raw == null) {
            return "OTHER";
        }
        String value = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
        if (value.contains("CHATGPT") || value.contains("OPENAI")) {
            return "CHATGPT";
        }
        if (value.contains("GEMINI") || value.contains("GOOGLE")) {
            return "GEMINI";
        }
        if (value.contains("PERPLEXITY")) {
            return "PERPLEXITY";
        }
        if (value.contains("YOUCOM") || value.equals("YOU")) {
            return "YOUCOM";
        }
        return ENGINES.contains(value) ? value : "OTHER";
    }

    static boolean truthy(Object raw) {
        if (raw instanceof Boolean) {
            return (Boolean) raw;
        }
        if (raw == null) {
            return false;
        }
        String value = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
        return value.equals("true") || value.equals("yes") || value.equals("y") || value.equals("1");
    }

    private Integer position(Object raw) {
        if (raw == null) {
            return null;
        }
        try {
            int value = raw instanceof Number
                    ? ((Number) raw).intValue()
                    : Integer.parseInt(String.valueOf(raw).trim());
            return value >= 1 && value <= 100 ? value : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String text(Object raw) {
        return raw == null ? null : String.valueOf(raw);
    }

    private String blankToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
