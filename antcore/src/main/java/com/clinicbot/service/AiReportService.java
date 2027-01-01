package com.clinicbot.service;

import com.clinicbot.domain.AiReport;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.AiReportRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI-Generated Reports (Analytics). Owner report generated from cached real
 * data only — SEO/GSC, GEO, GBP, Social Insights (incl. demographics/top
 * posts), funnel/leads/bookings/payments, chat learning digest (all via
 * StrategyEvidenceService) plus token usage. Exact numbers are cited;
 * a missing source is named with its connect/refresh step, never guessed.
 * A tenant with no data at all gets a deterministic no-data report (no LLM
 * call, no invented numbers). Token cost is recorded as a ChatLog with
 * intent "ai_report" so it shows in Token usage. Weekly auto-generate
 * Monday 08:00 Asia/Kuala_Lumpur, portal only — no email/WhatsApp send.
 */
@Service
public class AiReportService {

    private static final Logger log = LoggerFactory.getLogger(AiReportService.class);
    private static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");

    private final StrategyEvidenceService evidenceService;
    private final TokenUsageService tokenUsageService;
    private final LlmChatService llmChatService;
    private final AiReportRepository reportRepository;
    private final ChatLogRepository chatLogRepository;
    private final TenantRepository tenantRepository;

    public AiReportService(StrategyEvidenceService evidenceService,
                           TokenUsageService tokenUsageService,
                           LlmChatService llmChatService,
                           AiReportRepository reportRepository,
                           ChatLogRepository chatLogRepository,
                           TenantRepository tenantRepository) {
        this.evidenceService = evidenceService;
        this.tokenUsageService = tokenUsageService;
        this.llmChatService = llmChatService;
        this.reportRepository = reportRepository;
        this.chatLogRepository = chatLogRepository;
        this.tenantRepository = tenantRepository;
    }

    public List<Map<String, Object>> list(Tenant tenant) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (AiReport report : reportRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            out.add(row(report, false));
        }
        return out;
    }

    public Map<String, Object> get(Tenant tenant, Long id) {
        AiReport report = reportRepository.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Report not found."));
        return row(report, true);
    }

    public void delete(Tenant tenant, Long id) {
        AiReport report = reportRepository.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Report not found."));
        reportRepository.delete(report);
    }

    /** Manual Generate button. Duplicate clicks are guarded in the UI; each call stores one report. */
    public Map<String, Object> generate(Tenant tenant, String language) {
        return row(generateReport(tenant, normalizeLanguage(language), "manual"), true);
    }

    AiReport generateReport(Tenant tenant, String language, String generatedBy) {
        StrategyEvidenceService.Evidence evidence = evidenceService.build(tenant);
        String tokenSection = tokenSection(tenant);
        List<String> missing = missingLines(evidence);
        AiReport report = new AiReport();
        report.setTenantId(tenant.getId());
        report.setLanguage(language);
        report.setGeneratedBy(generatedBy);
        report.setSources(String.join(",", evidence.availableIds));
        if (evidence.availableIds.isEmpty() && tokenSection.isEmpty()) {
            // Honest empty state: no LLM call, no invented numbers.
            report.setTitle(noDataTitle(language));
            report.setBody(noDataBody(language, missing));
            report.setTokensUsed(0);
            return reportRepository.save(report);
        }
        StringBuilder user = new StringBuilder();
        user.append("Business: ").append(tenant.getName() == null ? "" : tenant.getName()).append("\n");
        user.append("Report date: ").append(LocalDate.now(KL)).append(" (Asia/Kuala_Lumpur)\n");
        user.append("Real company data (cite these exact numbers; never invent numbers that are not here):\n");
        user.append(evidence.promptSection).append("\n");
        if (!tokenSection.isEmpty()) {
            user.append(tokenSection).append("\n");
        }
        if (!missing.isEmpty()) {
            user.append("Data sources NOT available yet (do not guess their numbers; "
                    + "list each with its enable step under the missing-data heading): ")
                    .append(String.join("; ", missing)).append("\n");
        }
        String system = "You write a short owner report for a Malaysian business, in "
                + languageName(language) + ". Use only the real data given; cite exact numbers; "
                + "never invent prices, promotions, results or numbers. Structure exactly:\n"
                + "Line 1: a short headline verdict (max 90 chars, no markdown #).\n"
                + "Then these headings, translated into " + languageName(language) + ":\n"
                + "## Verdict — 2-3 sentences, headline numbers.\n"
                + "## What improved / what dropped — bullets, each with its number and change % where given.\n"
                + "## Ads performance — if Ads evidence is given: account, spend, results, cost per result, reach, frequency, CPM/CPC/CTR, best and worst campaign/ad set/ad by name with numbers, and whether to scale, pause/fix, refresh creative or tighten audience. Suggestion only, owner confirms in Marketing → Manage ads, never auto-spend. Omit if no Ads evidence.\n"
                + "## Top post / top query — name the best post and/or search query with its numbers; "
                + "if none in the data, say so in one line.\n"
                + "## Recommended actions — exactly 3 numbered actions, each tied to a cited number.\n"
                + "## Missing data — only if sources are listed as not available: each source + its enable step. "
                + "Omit this heading entirely when nothing is missing.\n"
                + "Keep the whole report under 500 words.";
        OpenAiClientService.LlmResult result = llmChatService.chatRoutedDifficulty(tenant, system,
                user.toString(), null, "ai report", null, LlmChatService.DIFFICULTY_COMPLEX);
        if (result == null || result.isError() || result.getContent() == null
                || result.getContent().trim().isEmpty()) {
            String detail = result == null || result.getContent() == null ? "" : result.getContent().trim();
            throw new IllegalArgumentException("AI report generation failed"
                    + (detail.isEmpty() ? ". Check the model connection and try again." : ": " + detail));
        }
        String[] titleBody = splitTitle(result.getContent().trim(), language);
        report.setTitle(titleBody[0]);
        report.setBody(titleBody[1]);
        report.setTokensUsed(Math.max(0, result.getTokens()));
        AiReport saved = reportRepository.save(report);
        recordTokenCost(tenant, saved, result);
        return saved;
    }

    /** Weekly owner report, Monday 08:00 KL. Tenants with no data are skipped. Portal only. */
    @Scheduled(cron = "0 0 8 * * MON", zone = "Asia/Kuala_Lumpur")
    public void weeklyReports() {
        Instant sixDaysAgo = Instant.now().minusSeconds(6L * 24 * 3600);
        for (Tenant tenant : tenantRepository.findAll()) {
            try {
                if (!tenant.isActive()) {
                    continue;
                }
                if (reportRepository.existsByTenantIdAndGeneratedByAndCreatedAtAfter(
                        tenant.getId(), "weekly", sixDaysAgo)) {
                    continue;
                }
                StrategyEvidenceService.Evidence evidence = evidenceService.build(tenant);
                if (evidence.availableIds.isEmpty()) {
                    continue;
                }
                generateReport(tenant, "en", "weekly");
            } catch (RuntimeException e) {
                log.warn("Weekly AI report failed for tenant {}: {}", tenant.getCode(), e.getMessage());
            }
        }
    }

    private void recordTokenCost(Tenant tenant, AiReport report, OpenAiClientService.LlmResult result) {
        ChatLog logRow = new ChatLog();
        logRow.setTenantId(tenant.getId());
        logRow.setWaUser("system:ai-report");
        logRow.setQuestion("AI report #" + report.getId() + " (" + report.getGeneratedBy() + ")");
        logRow.setAnswer(report.getTitle());
        logRow.setTokensUsed(Math.max(0, result.getTokens()));
        logRow.setIntent("ai_report");
        logRow.setOutcome("answered");
        logRow.setReplyModel(result.getProvider());
        logRow.setKeySource(result.getKeySource());
        chatLogRepository.save(logRow);
    }

    private String tokenSection(Tenant tenant) {
        try {
            Map<String, Object> usage = tokenUsageService.usage(tenant, 30);
            Object totalObj = usage.get("total");
            if (!(totalObj instanceof Map)) {
                return "";
            }
            Map<?, ?> total = (Map<?, ?>) totalObj;
            long replies = longOf(total.get("replies"));
            if (replies <= 0) {
                return "";
            }
            return "Chat / token evidence (last 30 days): " + replies + " bot replies, "
                    + longOf(total.get("tokens")) + " tokens, "
                    + total.get("tokensPerReply") + " tokens/reply, cache hit "
                    + total.get("cacheHitPercent") + "%, estimated cost RM"
                    + total.get("estimatedCostRm") + ".";
        } catch (RuntimeException e) {
            return "";
        }
    }

    static List<String> missingLines(StrategyEvidenceService.Evidence evidence) {
        List<String> missing = new ArrayList<String>();
        if (evidence == null) {
            return missing;
        }
        for (Map<String, Object> source : evidence.sources) {
            if (!Boolean.TRUE.equals(source.get("available"))) {
                missing.add(source.get("label") + " (" + source.get("hint") + ")");
            }
        }
        return missing;
    }

    static String normalizeLanguage(String language) {
        if (language == null) {
            return "en";
        }
        String lang = language.trim().toLowerCase();
        if ("ms".equals(lang) || "bm".equals(lang)) {
            return "ms";
        }
        if ("zh".equals(lang) || "cn".equals(lang)) {
            return "zh";
        }
        return "en";
    }

    static String languageName(String language) {
        if ("ms".equals(language)) {
            return "Bahasa Malaysia";
        }
        if ("zh".equals(language)) {
            return "Simplified Chinese";
        }
        return "English";
    }

    static String[] splitTitle(String generated, String language) {
        String text = generated.trim();
        int nl = text.indexOf('\n');
        if (nl > 0) {
            String first = text.substring(0, nl).replaceAll("^#+\\s*", "")
                    .replaceAll("^\\*\\*|\\*\\*$", "").trim();
            String rest = text.substring(nl + 1).trim();
            if (!first.isEmpty() && first.length() <= 160 && !rest.isEmpty()) {
                return new String[]{truncate(first, 200), rest};
            }
        }
        return new String[]{defaultTitle(language), text};
    }

    static String defaultTitle(String language) {
        String date = LocalDate.now(KL).format(DateTimeFormatter.ISO_LOCAL_DATE);
        if ("ms".equals(language)) {
            return "Laporan AI " + date;
        }
        if ("zh".equals(language)) {
            return "AI 报告 " + date;
        }
        return "AI report " + date;
    }

    static String noDataTitle(String language) {
        if ("ms".equals(language)) {
            return "Belum ada data untuk laporan";
        }
        if ("zh".equals(language)) {
            return "还没有数据可生成报告";
        }
        return "No data to report yet";
    }

    static String noDataBody(String language, List<String> missing) {
        StringBuilder body = new StringBuilder();
        if ("ms".equals(language)) {
            body.append("## Keputusan\nBelum ada data sebenar yang disambungkan, jadi tiada nombor untuk dilaporkan. "
                    + "Sambungkan sumber di bawah, kemudian tekan Jana laporan semula.\n\n## Data yang tiada\n");
        } else if ("zh".equals(language)) {
            body.append("## 结论\n还没有连接任何真实数据，所以没有数字可报告。先连接下面的数据源，再点生成报告。\n\n## 缺失数据\n");
        } else {
            body.append("## Verdict\nNo real data is connected yet, so there are no numbers to report. "
                    + "Connect the sources below, then press Generate report again.\n\n## Missing data\n");
        }
        if (missing.isEmpty()) {
            body.append("- SEO / GEO / GBP / Social / Funnel\n");
        } else {
            for (String line : missing) {
                body.append("- ").append(line).append("\n");
            }
        }
        return body.toString().trim();
    }

    private Map<String, Object> row(AiReport report, boolean withBody) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", report.getId());
        out.put("title", report.getTitle());
        out.put("language", report.getLanguage());
        out.put("generatedBy", report.getGeneratedBy());
        out.put("tokensUsed", report.getTokensUsed());
        out.put("sources", report.getSources() == null || report.getSources().isEmpty()
                ? new ArrayList<String>() : Arrays.asList(report.getSources().split(",")));
        out.put("createdAt", report.getCreatedAt() == null ? null : report.getCreatedAt().toString());
        if (withBody) {
            out.put("body", report.getBody());
        }
        return out;
    }

    private static long longOf(Object value) {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }

    private static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
