package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.CustomerPayment;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.CustomerPaymentRepository;
import com.clinicbot.repository.LeadRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Real-data evidence for Funnel Builder AI strategy generation.
 *
 * Reads only cached/derived data that already exists for the company:
 * Google Search Console cache, GEO check results, Google Business Profile
 * cache, Facebook/Instagram insights cache, funnel/lead/booking/payment
 * aggregates and the chat learning
 * digest. A source with no data is reported unavailable (with the exact
 * enable step) and contributes nothing to the prompt — numbers are never
 * invented, and a failing source never blocks strategy generation.
 * Aggregates only, lists capped, so token cost stays sane.
 */
@Service
public class StrategyEvidenceService {

    public static class Evidence {
        public final List<Map<String, Object>> sources = new ArrayList<Map<String, Object>>();
        public final List<String> availableIds = new ArrayList<String>();
        public String promptSection = "";
    }

    private final SocialInsightsService socialInsights;
    private final GoogleSearchConsoleService searchConsole;
    private final GoogleBusinessProfileService businessProfile;
    private final GeoReportService geoReport;
    private final LearningDigestService learningDigest;
    private final FunnelTrackingService funnelTracking;
    private final LeadRepository leadRepository;
    private final BookingRequestRepository bookingRepository;
    private final CustomerPaymentRepository paymentRepository;
    private final AdsManagementService adsManagement;

    public StrategyEvidenceService(SocialInsightsService socialInsights,
                                   GoogleSearchConsoleService searchConsole,
                                   GoogleBusinessProfileService businessProfile,
                                   GeoReportService geoReport,
                                   LearningDigestService learningDigest,
                                   FunnelTrackingService funnelTracking,
                                   LeadRepository leadRepository,
                                   BookingRequestRepository bookingRepository,
                                   CustomerPaymentRepository paymentRepository,
                                   AdsManagementService adsManagement) {
        this.socialInsights = socialInsights;
        this.searchConsole = searchConsole;
        this.businessProfile = businessProfile;
        this.geoReport = geoReport;
        this.learningDigest = learningDigest;
        this.funnelTracking = funnelTracking;
        this.leadRepository = leadRepository;
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.adsManagement = adsManagement;
    }

    public Evidence build(Tenant tenant) {
        Evidence evidence = new Evidence();
        StringBuilder prompt = new StringBuilder();
        seo(tenant, evidence, prompt);
        geo(tenant, evidence, prompt);
        gbp(tenant, evidence, prompt);
        social(tenant, evidence, prompt);
        ads(tenant, evidence, prompt);
        funnel(tenant, evidence, prompt);
        chat(tenant, evidence, prompt);
        String section = prompt.toString().trim();
        if (section.length() > 10000) {
            section = section.substring(0, 10000);
        }
        evidence.promptSection = section;
        return evidence;
    }

    // ---- SEO (Search Console cache) ------------------------------------

    private void seo(Tenant tenant, Evidence evidence, StringBuilder prompt) {
        try {
            Map<String, Object> view = searchConsole.view(tenant);
            Map<String, Object> range28 = map(view.get("range28"));
            Map<String, Object> range90 = map(view.get("range90"));
            if (range28 == null && range90 == null) {
                boolean connected = Boolean.TRUE.equals(view.get("connected"));
                source(evidence, "seo", "SEO", false, connected ? "no_data" : "not_connected", "",
                        connected
                                ? "Search Console connected — click Refresh in Analytics → SEO to sync data."
                                : "Connect Google Search Console in Analytics → SEO.");
                return;
            }
            String detail = range90 == null ? "" : num(range90.get("clicks")) + " clicks · "
                    + num(range90.get("impressions")) + " impressions (90d)";
            source(evidence, "seo", "SEO", true, "available", detail, "");
            prompt.append("SEO evidence (Google Search Console, property ")
                    .append(str(view.get("property"))).append("):\n");
            if (range28 != null) {
                prompt.append("- Last 28 days: ").append(totalsLine(range28)).append("\n");
            }
            if (range90 != null) {
                prompt.append("- Last 90 days: ").append(totalsLine(range90)).append("\n");
            }
            String trend = trendLine(list(view.get("dailySeries")));
            if (trend.length() > 0) {
                prompt.append("- Daily clicks trend: ").append(trend).append("\n");
            }
            List<Map<String, Object>> queries = maps(view.get("topQueries"));
            if (!queries.isEmpty()) {
                prompt.append("- Top search queries (90d):\n");
                int shown = 0;
                for (Map<String, Object> q : queries) {
                    if (shown++ >= 8) break;
                    prompt.append("  * \"").append(str(q.get("query"))).append("\": ")
                            .append(num(q.get("impressions"))).append(" impressions, ")
                            .append(num(q.get("clicks"))).append(" clicks, CTR ")
                            .append(pct(q.get("ctrPercent"))).append(", avg position ")
                            .append(pos(q.get("position"))).append("\n");
                }
                List<String> opportunities = new ArrayList<String>();
                for (Map<String, Object> q : queries) {
                    long impressions = longOf(q.get("impressions"));
                    double ctr = doubleOf(q.get("ctrPercent"));
                    double position = doubleOf(q.get("position"));
                    boolean strikingDistance = position >= 4 && position <= 15;
                    if (impressions >= 20 && (ctr < 3.0 || strikingDistance)
                            && opportunities.size() < 5) {
                        opportunities.add("\"" + str(q.get("query")) + "\" (" + impressions
                                + " impressions, " + num(q.get("clicks")) + " clicks, position "
                                + pos(q.get("position")) + ")");
                    }
                }
                if (!opportunities.isEmpty()) {
                    prompt.append("- SEO OPPORTUNITY queries (seen often, clicked rarely / "
                            + "striking distance): ").append(join(opportunities)).append("\n");
                }
            }
            List<Map<String, Object>> pages = maps(view.get("topPages"));
            if (!pages.isEmpty()) {
                prompt.append("- Top pages (90d):\n");
                int shown = 0;
                for (Map<String, Object> p : pages) {
                    if (shown++ >= 5) break;
                    prompt.append("  * ").append(truncate(str(p.get("page")), 120)).append(": ")
                            .append(num(p.get("impressions"))).append(" impressions, ")
                            .append(num(p.get("clicks"))).append(" clicks, position ")
                            .append(pos(p.get("position"))).append("\n");
                }
            }
        } catch (RuntimeException e) {
            source(evidence, "seo", "SEO", false, "error", "",
                    "SEO data could not be read — check Analytics → SEO.");
        }
    }

    private static String totalsLine(Map<String, Object> range) {
        return num(range.get("clicks")) + " clicks, " + num(range.get("impressions"))
                + " impressions, CTR " + pct(range.get("ctrPercent"))
                + ", avg position " + pos(range.get("position"));
    }

    /** First-half vs second-half daily clicks from the cached series. */
    static String trendLine(List<Object> daily) {
        List<Map<String, Object>> rows = maps(daily);
        if (rows.size() < 14) {
            return "";
        }
        int half = rows.size() / 2;
        long first = 0;
        long second = 0;
        for (int i = 0; i < rows.size(); i++) {
            if (i < half) {
                first += longOf(rows.get(i).get("clicks"));
            } else {
                second += longOf(rows.get(i).get("clicks"));
            }
        }
        String direction = second > first ? "rising" : second < first ? "falling" : "flat";
        return direction + " (" + first + " clicks first half vs " + second + " second half, "
                + rows.size() + " days)";
    }

    // ---- GEO (AI answer visibility) -------------------------------------

    private void geo(Tenant tenant, Evidence evidence, StringBuilder prompt) {
        try {
            Map<String, Object> report = geoReport.report(tenant);
            long total = longOf(report.get("totalChecks"));
            if (total <= 0) {
                source(evidence, "geo", "GEO", false, "no_data", "",
                        "Run GEO checks in Analytics → GEO (Run checks now).");
                return;
            }
            String detail = num(report.get("mentionRate")) + "% mentioned · "
                    + num(report.get("citationRate")) + "% cited (" + total + " checks)";
            source(evidence, "geo", "GEO", true, "available", detail, "");
            prompt.append("GEO evidence (AI answer visibility, ").append(total)
                    .append(" checks, ").append(num(report.get("autoChecks"))).append(" auto / ")
                    .append(num(report.get("manualChecks"))).append(" manual):\n");
            prompt.append("- Mention rate ").append(num(report.get("mentionRate")))
                    .append("%, citation rate ").append(num(report.get("citationRate")))
                    .append("%, visibility score ").append(num(report.get("visibilityScore")))
                    .append("/100\n");
            for (Map<String, Object> engine : maps(report.get("byEngine"))) {
                if (longOf(engine.get("checks")) <= 0) continue;
                prompt.append("- ").append(str(engine.get("engine"))).append(": mentioned ")
                        .append(num(engine.get("mentioned"))).append("/")
                        .append(num(engine.get("checks"))).append(", cited ")
                        .append(num(engine.get("cited"))).append("/")
                        .append(num(engine.get("checks"))).append("\n");
            }
            List<Map<String, Object>> byQuery = maps(report.get("byQuery"));
            if (!byQuery.isEmpty()) {
                prompt.append("- Tracked AI queries (mentioned/checks):\n");
                int shown = 0;
                for (Map<String, Object> q : byQuery) {
                    if (shown++ >= 8) break;
                    prompt.append("  * \"").append(str(q.get("query"))).append("\": ")
                            .append(num(q.get("mentioned"))).append("/")
                            .append(num(q.get("checks"))).append(" mentioned, ")
                            .append(num(q.get("cited"))).append(" cited\n");
                }
            }
            Map<String, Object> youCom = map(report.get("youCom"));
            if (youCom != null && longOf(youCom.get("checks")) > 0) {
                prompt.append("- You.com Malaysia search evidence: mentioned ")
                        .append(num(youCom.get("mentioned"))).append("/")
                        .append(num(youCom.get("checks"))).append(", own site cited ")
                        .append(num(youCom.get("cited"))).append("/")
                        .append(num(youCom.get("checks")));
                if (youCom.get("bestRank") != null) {
                    prompt.append(", best rank ").append(num(youCom.get("bestRank")));
                }
                prompt.append("\n");
                List<String> competitors = new ArrayList<String>();
                for (Map<String, Object> c : maps(youCom.get("competitors"))) {
                    if (competitors.size() >= 5) break;
                    competitors.add(str(c.get("domain")) + " (best rank " + num(c.get("bestRank"))
                            + ", in " + num(c.get("appearances")) + " checks)");
                }
                if (!competitors.isEmpty()) {
                    prompt.append("- Competitors You.com ranks for the tracked queries: ")
                            .append(join(competitors)).append("\n");
                }
                prompt.append("- Ground GEO/SEO suggestions in all three sources together: "
                        + "the Search Console queries above, the Google Business Profile evidence below, "
                        + "and these You.com competitor/citation results. Name the exact query, competitor "
                        + "and page/profile to improve; do not invent rankings.\n");
            }
            List<String> gaps = new ArrayList<String>();
            for (Map<String, Object> item : maps(report.get("readiness"))) {
                if (!Boolean.TRUE.equals(item.get("ok"))) {
                    gaps.add(str(item.get("detail")));
                }
            }
            if (!gaps.isEmpty()) {
                prompt.append("- GEO readiness gaps: ").append(join(gaps)).append("\n");
            }
        } catch (RuntimeException e) {
            source(evidence, "geo", "GEO", false, "error", "",
                    "GEO data could not be read — check Analytics → GEO.");
        }
    }

    // ---- GBP (Google Business Profile cache) ----------------------------

    private void gbp(Tenant tenant, Evidence evidence, StringBuilder prompt) {
        try {
            Map<String, Object> view = businessProfile.view(tenant);
            Map<String, Object> rating = map(view.get("rating"));
            Map<String, Object> performance = map(view.get("performance"));
            List<Map<String, Object>> keywords = maps(view.get("keywords"));
            List<Map<String, Object>> reviews = maps(view.get("reviews"));
            boolean hasData = (rating != null && longOf(rating.get("total")) > 0)
                    || performance != null || !keywords.isEmpty();
            if (!hasData) {
                if (Boolean.TRUE.equals(view.get("needsApproval"))) {
                    source(evidence, "gbp", "GBP", false, "approval_pending", "",
                            "Google Business Profile API approval pending — data appears "
                                    + "after approval, then click Refresh in Analytics → GBP.");
                } else if (Boolean.TRUE.equals(view.get("connected"))) {
                    source(evidence, "gbp", "GBP", false, "no_data", "",
                            "Business Profile connected — click Refresh in Analytics → GBP.");
                } else {
                    source(evidence, "gbp", "GBP", false, "not_connected", "",
                            "Connect Google Business Profile in Analytics → GBP.");
                }
                return;
            }
            String detail = rating == null ? "" : pos(rating.get("average")) + "★ · "
                    + num(rating.get("total")) + " reviews";
            source(evidence, "gbp", "GBP", true, "available", detail, "");
            prompt.append("Google Business Profile evidence");
            if (view.get("locationTitle") != null) {
                prompt.append(" (").append(str(view.get("locationTitle"))).append(")");
            }
            prompt.append(":\n");
            if (rating != null) {
                long unanswered = 0;
                for (Map<String, Object> review : reviews) {
                    if (!Boolean.TRUE.equals(review.get("hasReply"))) unanswered++;
                }
                prompt.append("- Rating ").append(pos(rating.get("average"))).append(" from ")
                        .append(num(rating.get("total"))).append(" reviews; ")
                        .append(unanswered).append(" of the latest ").append(reviews.size())
                        .append(" reviews have no owner reply\n");
            }
            if (performance != null) {
                Map<String, Object> metrics = map(performance.get("metrics"));
                prompt.append("- Last 28 days: ").append(num(performance.get("impressionsTotal")))
                        .append(" Maps/Search views");
                if (metrics != null) {
                    prompt.append(", ").append(num(metrics.get("WEBSITE_CLICKS")))
                            .append(" website clicks, ").append(num(metrics.get("CALL_CLICKS")))
                            .append(" calls, ").append(num(metrics.get("BUSINESS_DIRECTION_REQUESTS")))
                            .append(" direction requests, ")
                            .append(num(metrics.get("BUSINESS_CONVERSATIONS")))
                            .append(" conversations, ").append(num(metrics.get("BUSINESS_BOOKINGS")))
                            .append(" bookings");
                }
                prompt.append("\n");
            }
            if (!keywords.isEmpty()) {
                List<String> rows = new ArrayList<String>();
                for (Map<String, Object> kw : keywords) {
                    if (rows.size() >= 8) break;
                    String value = kw.get("threshold") != null
                            && longOf(kw.get("impressions")) <= 0
                            ? "<" + num(kw.get("threshold"))
                            : num(kw.get("impressions"));
                    rows.add("\"" + str(kw.get("keyword")) + "\" (" + value + " impressions)");
                }
                prompt.append("- Top Maps/Search keywords: ").append(join(rows)).append("\n");
            }
        } catch (RuntimeException e) {
            source(evidence, "gbp", "GBP", false, "error", "",
                    "Business Profile data could not be read — check Analytics → GBP.");
        }
    }

    // ---- Funnel / leads / bookings / revenue ----------------------------

    private void funnel(Tenant tenant, Evidence evidence, StringBuilder prompt) {
        try {
            Map<String, Object> summary = funnelTracking.summary(tenant.getId(), "en");
            Map<String, Object> counts = map(summary.get("counts"));
            List<Lead> leads = leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
            List<BookingRequest> bookings = bookingRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
            List<CustomerPayment> payments = paymentRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());

            long funnelTotal = 0;
            if (counts != null) {
                for (Object value : counts.values()) {
                    funnelTotal += longOf(value);
                }
            }
            if (funnelTotal <= 0 && leads.isEmpty() && bookings.isEmpty() && payments.isEmpty()) {
                source(evidence, "funnel", "Funnel", false, "no_data", "",
                        "No leads or bookings recorded yet — connect WhatsApp/Facebook/Instagram "
                                + "so enquiries start flowing in.");
                return;
            }
            long paidSen = 0;
            long paidCount = 0;
            for (CustomerPayment payment : payments) {
                if (CustomerPayment.PAID.equals(payment.getStatus()) && !payment.isMock()) {
                    paidSen += payment.getAmountSen();
                    paidCount++;
                }
            }
            String detail = leads.size() + " leads · " + bookings.size() + " bookings"
                    + (paidCount > 0 ? " · RM" + rm(paidSen) + " paid" : "");
            source(evidence, "funnel", "Funnel", true, "available", detail, "");
            prompt.append("Funnel evidence (Antcore records):\n");
            if (counts != null && funnelTotal > 0) {
                String[] steps = {"AWARE", "ENGAGE", "INTEREST", "BOOKING", "CONVERTED"};
                StringBuilder line = new StringBuilder("- People per step: ");
                long previous = -1;
                for (String step : steps) {
                    long value = longOf(counts.get(step));
                    line.append(step).append(" ").append(value);
                    if (previous > 0) {
                        line.append(" (").append(Math.round(value * 100.0 / previous))
                                .append("% of previous)");
                    }
                    line.append(" → ");
                    previous = value;
                }
                prompt.append(line.substring(0, line.length() - 3)).append("\n");
                prompt.append("- Engage→converted rate: ")
                        .append(pct(summary.get("conversionRatePercent"))).append("\n");
            }
            if (!leads.isEmpty()) {
                Map<String, long[]> byChannel = new LinkedHashMap<String, long[]>();
                long converted = 0;
                for (Lead lead : leads) {
                    String channel = lead.getChannel() == null || lead.getChannel().trim().isEmpty()
                            ? "whatsapp" : lead.getChannel().trim().toLowerCase(Locale.ROOT);
                    long[] row = byChannel.get(channel);
                    if (row == null) {
                        row = new long[]{0, 0};
                        byChannel.put(channel, row);
                    }
                    row[0]++;
                    if (lead.isConverted()) {
                        row[1]++;
                        converted++;
                    }
                }
                List<String> rows = new ArrayList<String>();
                for (Map.Entry<String, long[]> entry : byChannel.entrySet()) {
                    rows.add(entry.getKey() + " " + entry.getValue()[0] + " leads ("
                            + entry.getValue()[1] + " converted)");
                }
                prompt.append("- Leads by channel: ").append(join(rows))
                        .append("; total ").append(leads.size()).append(" leads, ")
                        .append(converted).append(" converted\n");
            }
            if (!bookings.isEmpty()) {
                Map<String, Long> byStatus = new LinkedHashMap<String, Long>();
                for (BookingRequest booking : bookings) {
                    String status = booking.getStatus() == null ? "UNKNOWN" : booking.getStatus();
                    Long current = byStatus.get(status);
                    byStatus.put(status, current == null ? 1L : current + 1L);
                }
                List<String> rows = new ArrayList<String>();
                for (Map.Entry<String, Long> entry : byStatus.entrySet()) {
                    rows.add(entry.getKey() + " " + entry.getValue());
                }
                prompt.append("- Booking requests by status: ").append(join(rows)).append("\n");
            }
            if (paidCount > 0) {
                prompt.append("- Paid revenue recorded: RM").append(rm(paidSen))
                        .append(" across ").append(paidCount).append(" paid payment(s)\n");
            }
        } catch (RuntimeException e) {
            source(evidence, "funnel", "Funnel", false, "error", "",
                    "Funnel data could not be read.");
        }
    }

    // ---- Social (Facebook / Instagram insights cache) -------------------

    private void social(Tenant tenant, Evidence evidence, StringBuilder prompt) {
        try {
            Map<String, Object> view = socialInsights.view(tenant);
            StringBuilder lines = new StringBuilder();
            String detail = "";
            for (String platform : new String[]{"facebook", "instagram"}) {
                Map<String, Object> row = map(view.get(platform));
                if (row == null) continue;
                Map<String, Object> metrics = map(row.get("metrics"));
                Map<String, Object> demographics = map(row.get("demographics"));
                List<Map<String, Object>> topPosts = maps(row.get("topPosts"));
                boolean hasMetrics = metrics != null && !metrics.isEmpty();
                boolean hasAudience = demographics != null
                        && (!maps(demographics.get("gender")).isEmpty()
                        || !maps(demographics.get("age")).isEmpty()
                        || !maps(demographics.get("cities")).isEmpty()
                        || !maps(demographics.get("countries")).isEmpty());
                if (!hasMetrics && !hasAudience && topPosts.isEmpty()) continue;
                String label = "facebook".equals(platform) ? "Facebook" : "Instagram";
                if (hasMetrics) {
                lines.append("- ").append(label);
                if (!str(row.get("accountName")).isEmpty()) {
                    lines.append(" (").append(str(row.get("accountName"))).append(")");
                }
                lines.append(" last 30 days vs previous 30 days:");
                String[] keys = {"views", "viewsOrganic", "viewsAds", "viewers", "reach",
                        "interactions", "visits", "videoViews", "follows", "unfollows",
                        "conversations", "accountsEngaged"};
                boolean first = true;
                for (String key : keys) {
                    Map<String, Object> metric = map(metrics.get(key));
                    if (metric == null) continue;
                    lines.append(first ? " " : "; ");
                    first = false;
                    lines.append(key).append(" ").append(num(metric.get("current")));
                    if (metric.get("changePct") instanceof Number) {
                        double change = ((Number) metric.get("changePct")).doubleValue();
                        lines.append(" (").append(change >= 0 ? "+" : "")
                                .append(String.format(Locale.US, "%.1f", change)).append("%)");
                    }
                }
                if (row.get("followersTotal") instanceof Number) {
                    lines.append("; total followers ")
                            .append(num(row.get("followersTotal")));
                }
                Map<String, Object> organic = map(metrics.get("viewsOrganic"));
                Map<String, Object> ads = map(metrics.get("viewsAds"));
                if (organic != null && ads != null
                        && organic.get("current") instanceof Number
                        && ads.get("current") instanceof Number) {
                    long organicViews = ((Number) organic.get("current")).longValue();
                    long adsViews = ((Number) ads.get("current")).longValue();
                    long splitTotal = organicViews + adsViews;
                    if (splitTotal > 0) {
                        lines.append("; organic share of views ")
                                .append(String.format(Locale.US, "%.1f",
                                        organicViews * 100.0 / splitTotal))
                                .append("% (ads ")
                                .append(String.format(Locale.US, "%.1f",
                                        adsViews * 100.0 / splitTotal))
                                .append("%) — judge whether reach is bought or earned");
                    }
                }
                Map<String, Object> watchTime = map(metrics.get("watchTime"));
                if (watchTime != null && watchTime.get("current") instanceof Number) {
                    long minutes = ((Number) watchTime.get("current")).longValue() / 60000L;
                    lines.append("; watch time ").append(minutes / 60).append("h ")
                            .append(minutes % 60).append("m");
                    if (watchTime.get("changePct") instanceof Number) {
                        double change = ((Number) watchTime.get("changePct")).doubleValue();
                        lines.append(" (").append(change >= 0 ? "+" : "")
                                .append(String.format(Locale.US, "%.1f", change)).append("%)");
                    }
                }
                lines.append("\n");
                Map<String, Object> postInsights = map(row.get("postInsights"));
                List<Map<String, Object>> formats = postInsights == null
                        ? java.util.Collections.<Map<String, Object>>emptyList()
                        : maps(postInsights.get("formats"));
                if (!formats.isEmpty()) {
                    StringBuilder formatLine = new StringBuilder("- " + label + " content formats (30d):");
                    boolean firstFormat = true;
                    for (Map<String, Object> format : formats) {
                        formatLine.append(firstFormat ? " " : "; ");
                        firstFormat = false;
                        formatLine.append(str(format.get("format")))
                                .append(" views ").append(num(format.get("views")))
                                .append(", interactions ").append(num(format.get("interactions")))
                                .append(", published ").append(num(format.get("published")));
                    }
                    lines.append(formatLine).append("\n");
                }
                if (detail.isEmpty()) {
                    Map<String, Object> views = map(metrics.get("views"));
                    if (views != null) {
                        detail = label + " views " + num(views.get("current")) + " (30d)";
                    }
                }
                }
                if (hasAudience) {
                    String audience = audienceLine(label, demographics);
                    if (!audience.isEmpty()) {
                        lines.append("- ").append(audience).append("\n");
                        if (detail.isEmpty()) detail = label + " audience synced";
                    }
                }
                if (!topPosts.isEmpty()) {
                    lines.append("- ").append(bestPostLine(label, topPosts)).append("\n");
                    if (detail.isEmpty()) detail = label + " top post synced";
                }
            }
            if (lines.length() == 0) {
                Map<String, Object> fb = map(view.get("facebook"));
                boolean connected = fb != null && Boolean.TRUE.equals(fb.get("connected"));
                source(evidence, "social", "Social", false,
                        connected ? "no_data" : "not_connected", "",
                        connected
                                ? "Facebook/Instagram connected — click Refresh in Analytics \u2192 Social Insights (reconnect Facebook granting read_insights + instagram_manage_insights if permission is missing)."
                                : "Connect Facebook (Instagram connects together) to sync social insights.");
                return;
            }
            source(evidence, "social", "Social", true, "available", detail, "");
            prompt.append("Social evidence (Meta Graph API insights; cite the % changes, "
                    + "audience demographics and best-post/platform signal when recommending "
                    + "target audience, content cadence, format, language and location):\n");
            prompt.append(lines);
        } catch (RuntimeException e) {
            source(evidence, "social", "Social", false, "error", "",
                    "Social insights could not be read — check Analytics \u2192 Social Insights.");
        }
    }

    private static String audienceLine(String label, Map<String, Object> demographics) {
        List<String> parts = new ArrayList<String>();
        addTopDemographic(parts, "gender", maps(demographics.get("gender")));
        addTopDemographic(parts, "age", maps(demographics.get("age")));
        addTopDemographic(parts, "city", maps(demographics.get("cities")));
        addTopDemographic(parts, "country", maps(demographics.get("countries")));
        if (parts.isEmpty()) return "";
        return label + " audience demographics: " + join(parts);
    }

    private static void addTopDemographic(List<String> parts, String kind,
                                          List<Map<String, Object>> rows) {
        if (rows.isEmpty()) return;
        Map<String, Object> top = rows.get(0);
        // Age rows are age-ordered for display; pick the largest for evidence.
        if ("age".equals(kind)) {
            for (Map<String, Object> row : rows) {
                if (longOf(row.get("value")) > longOf(top.get("value"))) top = row;
            }
        }
        String part = "top " + kind + " " + str(top.get("label"))
                + " " + num(top.get("value"));
        if (top.get("percent") instanceof Number) {
            part += " (" + String.format(Locale.US, "%.1f",
                    ((Number) top.get("percent")).doubleValue()) + "%)";
        }
        parts.add(part);
    }

    private static String bestPostLine(String label, List<Map<String, Object>> topPosts) {
        Map<String, Object> best = topPosts.get(0);
        Map<String, Object> metrics = map(best.get("metrics"));
        StringBuilder line = new StringBuilder();
        line.append(label).append(" best recent content");
        String mediaType = str(best.get("mediaType"));
        if (!mediaType.isEmpty()) line.append(" (").append(mediaType).append(")");
        line.append(": ");
        List<String> values = new ArrayList<String>();
        if (metrics != null) {
            for (String key : new String[]{"views", "reach", "interactions", "clicks",
                    "saved", "shares", "replies"}) {
                if (metrics.get(key) instanceof Number) {
                    values.add(key + " " + num(metrics.get(key)));
                }
            }
        }
        line.append(values.isEmpty() ? "insights synced" : join(values));
        String caption = truncate(str(best.get("caption")).replaceAll("\\s+", " "), 120);
        if (!caption.isEmpty()) line.append(" — \"").append(caption).append("\"");
        long totalViews = 0;
        long totalInteractions = 0;
        for (Map<String, Object> post : topPosts) {
            Map<String, Object> postMetrics = map(post.get("metrics"));
            if (postMetrics != null) {
                totalViews += longOf(postMetrics.get("views"));
                totalInteractions += longOf(postMetrics.get("interactions"));
            }
        }
        line.append("; top ").append(topPosts.size()).append(" posts/stories total views ")
                .append(num(Long.valueOf(totalViews))).append(", interactions ")
                .append(num(Long.valueOf(totalInteractions)));
        return line.toString();
    }


    // ---- Meta ads (selected/matched ad account, last 30 days) -----------

    private void ads(Tenant tenant, Evidence evidence, StringBuilder prompt) {
        try {
            Map<String, Object> view = adsManagement.view(tenant, "last_30d", null);
            if (!"ok".equals(str(view.get("status"))) || Boolean.TRUE.equals(view.get("sample"))) {
                source(evidence, "ads", "Ads", false, "not_connected", "",
                        "Connect Facebook in Marketing → Manage ads and pick your ad account to include ads data.");
                return;
            }
            List<Map<String, Object>> campaigns = maps(view.get("campaigns"));
            List<Map<String, Object>> adsets = maps(view.get("adsets"));
            List<Map<String, Object>> ads = maps(view.get("ads"));
            String currency = str(view.get("currency")).isEmpty() ? "MYR" : str(view.get("currency"));
            double spend = sum(campaigns, "spend"), results = sum(campaigns, "results");
            double reach = sum(campaigns, "reach"), impressions = sum(campaigns, "impressions");
            long active = campaigns.stream().filter(r -> "ACTIVE".equalsIgnoreCase(str(r.get("effectiveStatus")))).count();
            String detail = str(view.get("accountName")) + " · " + money(currency, spend) + " spent · "
                    + fmt(results) + " results (30d)";
            source(evidence, "ads", "Ads", true, "available", detail, "");
            prompt.append("Ads evidence (Meta ad account ").append(str(view.get("accountName")))
                    .append(", last 30 days, currency ").append(currency).append("):\n");
            prompt.append("- Totals: spend ").append(money(currency, spend))
                    .append(", results ").append(fmt(results))
                    .append(results > 0 ? ", cost per result " + money(currency, spend / results) : "")
                    .append(", reach ").append(fmt(reach)).append(", impressions ").append(fmt(impressions))
                    .append(", frequency ").append(impressions > 0 && reach > 0 ? fmt2(impressions / reach) : "—")
                    .append(", CPM ").append(impressions > 0 ? money(currency, spend / impressions * 1000) : "—")
                    .append(", link clicks ").append(fmt(sum(campaigns, "linkClicks")))
                    .append(", CTR ").append(impressions > 0 ? fmt2(sum(campaigns, "linkClicks") / impressions * 100) + "%" : "—")
                    .append(", CPC ").append(sum(campaigns, "linkClicks") > 0 ? money(currency, spend / sum(campaigns, "linkClicks")) : "—")
                    .append("; ").append(campaigns.size()).append(" campaigns (").append(active)
                    .append(" active), ").append(adsets.size()).append(" ad sets, ").append(ads.size()).append(" ads\n");
            prompt.append("- Campaigns by spend (objective, delivery, budget, schedule, results, cost/result, reach, frequency, CPM, CPC, CTR):\n");
            for (Map<String, Object> r : topBy(campaigns, "spend", 8)) prompt.append("  * ").append(adsLine(r, currency)).append("\n");
            prompt.append("- Top ad sets by results:\n");
            for (Map<String, Object> r : topBy(adsets, "results", 5)) prompt.append("  * ").append(adsLine(r, currency)).append("\n");
            prompt.append("- Top ads by results (creative performance):\n");
            for (Map<String, Object> r : topBy(ads, "results", 5)) prompt.append("  * ").append(adsLine(r, currency)).append("\n");
            List<Map<String, Object>> worst = new ArrayList<Map<String, Object>>();
            for (Map<String, Object> r : campaigns) if (dbl(r.get("spend")) > 0) worst.add(r);
            Collections.sort(worst, Comparator.comparingDouble((Map<String, Object> r) -> dbl(r.get("costPerResult"))).reversed());
            if (!worst.isEmpty()) {
                prompt.append("- Highest cost-per-result campaigns (pause/fix candidates, owner must confirm):\n");
                for (int i = 0; i < Math.min(3, worst.size()); i++)
                    prompt.append("  * ").append(adsLine(worst.get(i), currency)).append("\n");
            }
            prompt.append("- Ads strategy rules: recommend scale only proven low cost-per-result winners, "
                    + "pause/fix high cost or zero-result spend, refresh creative when frequency is high and CTR low, "
                    + "tighten audience/placements when CPM/CPC is high; suggestions only, owner confirms in "
                    + "Marketing → Manage ads before any budget, pause or activation change — never auto-spend.\n");
        } catch (RuntimeException e) {
            source(evidence, "ads", "Ads", false, "error", "", "Ads data could not be read — open Marketing → Manage ads to check the connection.");
        }
    }

    static String adsLine(Map<String, Object> r, String currency) {
        StringBuilder s = new StringBuilder();
        s.append('"').append(truncate(str(r.get("name")), 80)).append('"');
        if (!str(r.get("objective")).isEmpty()) s.append(" objective ").append(str(r.get("objective")));
        s.append(", delivery ").append(str(r.get("effectiveStatus")).isEmpty() ? str(r.get("status")) : str(r.get("effectiveStatus")));
        if (dbl(r.get("dailyBudget")) > 0) s.append(", budget ").append(money(currency, dbl(r.get("dailyBudget")) / 100)).append("/day");
        else if (dbl(r.get("lifetimeBudget")) > 0) s.append(", lifetime budget ").append(money(currency, dbl(r.get("lifetimeBudget")) / 100));
        String start = str(r.get("startTime")).isEmpty() ? str(r.get("start_time")) : str(r.get("startTime"));
        String end = str(r.get("endTime")).isEmpty() ? (str(r.get("end_time")).isEmpty() ? str(r.get("stop_time")) : str(r.get("end_time"))) : str(r.get("endTime"));
        if (!start.isEmpty() || !end.isEmpty()) s.append(", schedule ").append(start).append(" to ").append(end.isEmpty() ? "ongoing" : end);
        s.append(", spend ").append(money(currency, dbl(r.get("spend"))))
         .append(", results ").append(fmt(dbl(r.get("results"))))
         .append(str(r.get("resultType")).isEmpty() ? "" : " " + str(r.get("resultType")))
         .append(", cost/result ").append(dbl(r.get("costPerResult")) > 0 ? money(currency, dbl(r.get("costPerResult"))) : "—")
         .append(", reach ").append(fmt(dbl(r.get("reach"))))
         .append(", frequency ").append(str(r.get("frequency")).isEmpty() ? "—" : str(r.get("frequency")))
         .append(", impressions ").append(fmt(dbl(r.get("impressions"))))
         .append(", CPM ").append(str(r.get("cpm")).isEmpty() ? "—" : money(currency, dbl(r.get("cpm"))))
         .append(", CPC ").append(str(r.get("cpcLink")).isEmpty() ? "—" : money(currency, dbl(r.get("cpcLink"))))
         .append(", CTR ").append(str(r.get("ctrLink")).isEmpty() ? "—" : fmt2(dbl(r.get("ctrLink"))) + "%")
         .append(", link clicks ").append(fmt(dbl(r.get("linkClicks"))))
         .append(dbl(r.get("videoPlays")) > 0 ? ", video plays " + fmt(dbl(r.get("videoPlays"))) + ", avg watch " + fmt2(dbl(r.get("videoAvgSeconds"))) + "s, hook rate " + fmt2(dbl(r.get("hookRate"))) + "%, hold rate " + fmt2(dbl(r.get("holdRate"))) + "%, time watched " + fmt(dbl(r.get("videoWatchSeconds"))) + "s" : "");
        return s.toString();
    }

    private static List<Map<String, Object>> topBy(List<Map<String, Object>> rows, String key, int limit) {
        List<Map<String, Object>> sorted = new ArrayList<Map<String, Object>>(rows);
        Collections.sort(sorted, Comparator.comparingDouble((Map<String, Object> r) -> dbl(r.get(key))).reversed());
        return sorted.subList(0, Math.min(limit, sorted.size()));
    }
    private static double sum(List<Map<String, Object>> rows, String key) {
        double total = 0; for (Map<String, Object> r : rows) total += dbl(r.get(key)); return total;
    }
    static double dbl(Object v) {
        if (v instanceof Number) return ((Number) v).doubleValue();
        try { return v == null || str(v).isEmpty() ? 0 : Double.parseDouble(str(v)); }
        catch (RuntimeException e) { return 0; }
    }
    private static String money(String currency, double v) {
        return ("MYR".equals(currency) ? "RM" : currency + " ") + String.format(Locale.US, "%,.2f", v);
    }
    private static String fmt(double v) { return String.format(Locale.US, "%,.0f", v); }
    private static String fmt2(double v) { return String.format(Locale.US, "%.2f", v); }

    // ---- Chat insights (learning digest) --------------------------------

    private void chat(Tenant tenant, Evidence evidence, StringBuilder prompt) {
        try {
            Map<String, Object> digest = learningDigest.digestFor(tenant);
            long unanswered = longOf(digest.get("unansweredCount"));
            long corrections = longOf(digest.get("correctionsCount"));
            long pending = longOf(digest.get("pendingCount"));
            List<Object> top = list(digest.get("topQuestions"));
            if (pending <= 0 && top.isEmpty()) {
                source(evidence, "chat", "Chat insights", false, "no_data", "",
                        "No unanswered-question data yet — it builds up as customers chat.");
                return;
            }
            source(evidence, "chat", "Chat insights", true, "available",
                    unanswered + " unanswered · " + corrections + " corrections", "");
            prompt.append("Chat evidence (customer questions the bot could not fully answer):\n");
            prompt.append("- ").append(unanswered).append(" unanswered question cluster(s), ")
                    .append(corrections).append(" correction(s) waiting for review\n");
            int shown = 0;
            for (Object question : top) {
                if (shown++ >= 5) break;
                prompt.append("  * \"").append(truncate(str(question), 160)).append("\"\n");
            }
        } catch (RuntimeException e) {
            source(evidence, "chat", "Chat insights", false, "error", "",
                    "Chat insights could not be read.");
        }
    }

    // ---- helpers ---------------------------------------------------------

    private static void source(Evidence evidence, String id, String label, boolean available,
                               String state, String detail, String hint) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", id);
        row.put("label", label);
        row.put("available", Boolean.valueOf(available));
        row.put("state", state);
        row.put("detail", detail == null ? "" : detail);
        row.put("hint", hint == null ? "" : hint);
        evidence.sources.add(row);
        if (available) {
            evidence.availableIds.add(id);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        return value instanceof List ? (List<Object>) value : new ArrayList<Object>();
    }

    private static List<Map<String, Object>> maps(Object value) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Object item : list(value)) {
            Map<String, Object> row = map(item);
            if (row != null) out.add(row);
        }
        return out;
    }

    static long longOf(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }

    static double doubleOf(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : 0D;
    }

    private static String num(Object value) {
        return String.format(Locale.US, "%,d", longOf(value));
    }

    private static String pct(Object value) {
        return String.format(Locale.US, "%.2f%%", doubleOf(value));
    }

    private static String pos(Object value) {
        return value instanceof Number
                ? String.format(Locale.US, "%.1f", ((Number) value).doubleValue()) : "—";
    }

    private static String rm(long sen) {
        return String.format(Locale.US, "%,.2f", sen / 100.0);
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    private static String join(List<String> values) {
        StringBuilder out = new StringBuilder();
        for (String value : values) {
            if (out.length() > 0) out.append("; ");
            out.append(value);
        }
        return out.toString();
    }
}
