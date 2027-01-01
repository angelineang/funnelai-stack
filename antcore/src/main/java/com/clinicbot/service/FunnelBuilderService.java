package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.FunnelEvent;
import com.clinicbot.domain.FunnelStep;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.FunnelEventRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class FunnelBuilderService {

    private static final String[][] STAGES = {
            {"TOFU", "AWARE"},
            {"MOFU", "ENGAGE,INTEREST"},
            {"BOFU", "BOOKING,CONVERTED"},
            {"POST", ""},
            {"ADVOCACY", ""}
    };

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final KnowledgeChunkRepository knowledgeChunkRepository;
    private final FunnelTrackingService funnelTrackingService;
    private final ChannelConnectService channelConnectService;
    private final ObjectMapper objectMapper;
    private final LlmChatService llmChatService;
    private final LeadRepository leadRepository;
    private final ChatLogRepository chatLogRepository;
    private final FunnelEventRepository funnelEventRepository;
    private final StrategyEvidenceService strategyEvidenceService;

    public FunnelBuilderService(TenantService tenantService,
                                TenantRepository tenantRepository,
                                KnowledgeChunkRepository knowledgeChunkRepository,
                                FunnelTrackingService funnelTrackingService,
                                ChannelConnectService channelConnectService,
                                ObjectMapper objectMapper,
                                LlmChatService llmChatService,
                                LeadRepository leadRepository,
                                ChatLogRepository chatLogRepository,
                                FunnelEventRepository funnelEventRepository,
                                StrategyEvidenceService strategyEvidenceService) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.funnelTrackingService = funnelTrackingService;
        this.channelConnectService = channelConnectService;
        this.objectMapper = objectMapper;
        this.llmChatService = llmChatService;
        this.leadRepository = leadRepository;
        this.chatLogRepository = chatLogRepository;
        this.funnelEventRepository = funnelEventRepository;
        this.strategyEvidenceService = strategyEvidenceService;
    }

    public Map<String, Object> view(String tenantCode) {
        return buildView(tenantService.requireByCode(tenantCode), null);
    }

    private Map<String, Object> buildView(Tenant tenant,
                                          StrategyEvidenceService.Evidence evidence) {
        String template = tenant.getIndustryTemplate();
        boolean loaded = "beauty".equals(template);
        Map<String, Object> summary = funnelTrackingService.summary(tenant.getId(), "en");
        List<CompanyChannel> linked = channelConnectService.fresh(tenant.getId());
        long reach = 0L;
        long impressions = 0L;
        long clicks = 0L;
        double spend = 0D;
        StringBuilder sources = new StringBuilder();
        for (CompanyChannel channel : linked) {
            if (channel.getReachCount() != null) {
                reach += channel.getReachCount().longValue();
            }
            if (channel.getImpressionCount() != null) {
                impressions += channel.getImpressionCount().longValue();
            }
            if (channel.getClickCount() != null) {
                clicks += channel.getClickCount().longValue();
            }
            if (channel.getSpendAmount() != null) {
                spend += channel.getSpendAmount().doubleValue();
            }
            if (channel.hasLogin() && "ok".equals(channel.getInsightsStatus())
                    && channel.getAccountName() != null && channel.getAccountName().length() > 0) {
                if (sources.length() > 0) {
                    sources.append(", ");
                }
                sources.append(channel.getAccountName());
            }
        }
        String ctr = impressions <= 0 ? "0" : String.format(java.util.Locale.US, "%.2f%%", (clicks * 100D) / impressions);
        String cost = String.format(java.util.Locale.US, "%.2f", spend);

        List<Map<String, Object>> templates = new ArrayList<Map<String, Object>>();
        for (String[] row : IndustryCatalog.all()) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("id", row[0]);
            item.put("name", row[1]);
            item.put("loaded", Boolean.valueOf("beauty".equals(row[0])));
            templates.add(item);
        }

        long convertedCustomers = 0;
        long stampHolders = 0;
        long referralLeads = 0;
        for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (lead.isConverted()) {
                convertedCustomers++;
            }
            if (lead.getLoyaltyStamps() != null && lead.getLoyaltyStamps().intValue() > 0) {
                stampHolders++;
            }
            if (lead.getReferralSource() != null && !lead.getReferralSource().trim().isEmpty()) {
                referralLeads++;
            }
        }

        List<Map<String, Object>> stages = new ArrayList<Map<String, Object>>();
        for (String[] stage : STAGES) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", stage[0]);
            List<Map<String, Object>> events = new ArrayList<Map<String, Object>>();
            boolean recorded = true;
            if (stage[1].length() > 0) {
                String[] steps = stage[1].split(",");
                for (String step : steps) {
                    Map<String, Object> event = new LinkedHashMap<String, Object>();
                    event.put("step", step);
                    event.put("count", Long.valueOf(count(summary, step)));
                    events.add(event);
                }
            } else if ("POST".equals(stage[0])) {
                events.add(event("CONVERTED_CUSTOMERS", convertedCustomers));
                events.add(event("STAMP_HOLDERS", stampHolders));
            } else if ("ADVOCACY".equals(stage[0])) {
                events.add(event("REFERRAL_LEADS", referralLeads));
            }
            long stageTotal = 0;
            for (Map<String, Object> event : events) {
                stageTotal += ((Number) event.get("count")).longValue();
            }
            row.put("recorded", Boolean.valueOf(recorded));
            row.put("events", events);
            row.put("total", Long.valueOf(stageTotal));
            boolean ads = "TOFU".equals(stage[0]);
            row.put("reach", Long.valueOf(ads ? reach : 0L));
            row.put("ctr", ads ? ctr : "0");
            row.put("cost", ads ? cost : "0");
            stages.add(row);
        }

        List<Map<String, Object>> knowledge = new ArrayList<Map<String, Object>>();
        if (loaded) {
            for (KnowledgeChunk chunk : knowledgeChunkRepository.findByTenantId(tenant.getId())) {
                if (chunk.getTitle() == null || chunk.getTitle().trim().isEmpty()) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("title", chunk.getTitle());
                item.put("source", "KNOWLEDGE");
                knowledge.add(item);
            }
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("template", template);
        out.put("templateName", templateName(template));
        out.put("loaded", Boolean.valueOf(loaded));
        out.put("templates", templates);
        out.put("stages", stages);
        out.put("knowledge", knowledge);
        out.put("strategies", readStrategies(tenant));
        out.put("channels", channels(linked, tenant));
        out.put("channelInsights", channelInsights(linked));
        out.put("channelSource", sources.toString());
        StrategyEvidenceService.Evidence ev = evidence == null
                ? strategyEvidenceService.build(tenant) : evidence;
        out.put("strategySources", ev.sources);
        return out;
    }


    /**
     * People/events behind one stage-metric row (pop-out). Tenant-scoped,
     * IC never included, phone-like contacts masked to last 4 digits.
     * Steps: AWARE/ENGAGE/INTEREST/BOOKING/CONVERTED (funnel events) and
     * CONVERTED_CUSTOMERS/STAMP_HOLDERS/REFERRAL_LEADS (lead-derived).
     */
    public Map<String, Object> events(String tenantCode, String step, String query, int page, int size) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        String key = step == null ? "" : step.trim().toUpperCase(java.util.Locale.ROOT);
        int pageSize = Math.max(5, Math.min(50, size <= 0 ? 20 : size));
        int pageNo = Math.max(0, page);
        List<Lead> tenantLeads = leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        Map<String, Lead> byWaUser = new HashMap<String, Lead>();
        for (Lead lead : tenantLeads) {
            if (lead.getWaUser() != null) {
                byWaUser.put(lead.getWaUser(), lead);
            }
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        FunnelStep funnelStep = null;
        try {
            funnelStep = FunnelStep.valueOf(key);
        } catch (IllegalArgumentException ignored) {
            funnelStep = null;
        }
        if (funnelStep != null) {
            java.util.Set<String> seenPeople = new java.util.HashSet<String>();
            for (FunnelEvent e : funnelEventRepository
                    .findByTenantIdAndStepOrderByCreatedAtDesc(tenant.getId(), funnelStep)) {
                // Latest row per person + topic only: repeat events from the
                // same customer (sync imports, repeat questions) collapse.
                if (e.getWaUser() != null && !e.getWaUser().trim().isEmpty()) {
                    String topicKey = notBlank(e.getTreatment()) ? e.getTreatment().trim().toLowerCase(java.util.Locale.ROOT)
                            : notBlank(e.getUtmCampaign()) ? e.getUtmCampaign().trim().toLowerCase(java.util.Locale.ROOT) : "";
                    if (!seenPeople.add(e.getWaUser() + "|" + topicKey)) {
                        continue;
                    }
                }
                Lead lead = e.getWaUser() == null ? null : byWaUser.get(e.getWaUser());
                String channel = lead != null && notBlank(lead.getChannel()) ? lead.getChannel()
                        : notBlank(e.getUtmSource()) ? e.getUtmSource()
                        : e.getWaUser() != null ? "whatsapp" : "";
                String topic = notBlank(e.getTreatment()) ? e.getTreatment()
                        : notBlank(e.getUtmCampaign()) ? e.getUtmCampaign()
                        : lead != null ? lead.getInterestTreatment() : null;
                rows.add(personRow(e.getId(), lead, e.getWaUser(), channel, topic,
                        e.getCreatedAt(), stageOf(key)));
            }
        } else if ("CONVERTED_CUSTOMERS".equals(key) || "STAMP_HOLDERS".equals(key)
                || "REFERRAL_LEADS".equals(key)) {
            for (Lead lead : tenantLeads) {
                boolean match = "CONVERTED_CUSTOMERS".equals(key) ? lead.isConverted()
                        : "STAMP_HOLDERS".equals(key)
                                ? lead.getLoyaltyStamps() != null && lead.getLoyaltyStamps().intValue() > 0
                                : notBlank(lead.getReferralSource());
                if (!match) {
                    continue;
                }
                String topic = "STAMP_HOLDERS".equals(key)
                        ? lead.getLoyaltyStamps() + " stamps"
                        : "REFERRAL_LEADS".equals(key) ? lead.getReferralSource()
                        : lead.getInterestTreatment();
                rows.add(personRow(lead.getId(), lead, lead.getWaUser(),
                        notBlank(lead.getChannel()) ? lead.getChannel() : "whatsapp", topic,
                        lead.getLastMessageAt(), stageOf(key)));
            }
        } else {
            throw new IllegalArgumentException("Unknown funnel step.");
        }
        String q = query == null ? "" : query.trim().toLowerCase(java.util.Locale.ROOT);
        List<Map<String, Object>> filtered = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            if (q.length() == 0 || searchable(row).contains(q)) {
                filtered.add(row);
            }
        }
        int total = filtered.size();
        int from = Math.min(total, pageNo * pageSize);
        int to = Math.min(total, from + pageSize);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("step", key);
        out.put("stage", stageOf(key));
        out.put("total", Integer.valueOf(total));
        out.put("page", Integer.valueOf(pageNo));
        out.put("size", Integer.valueOf(pageSize));
        out.put("rows", new ArrayList<Map<String, Object>>(filtered.subList(from, to)));
        return out;
    }

    private static Map<String, Object> personRow(Object id, Lead lead, String waUser, String channel,
                                                 String topic, java.time.Instant at, String stage) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", id == null ? "" : String.valueOf(id));
        String name = lead != null && notBlank(lead.getName()) ? lead.getName() : "";
        row.put("name", scrub(name));
        row.put("anonymous", Boolean.valueOf(name.length() == 0));
        row.put("contactMasked", maskContact(lead != null && notBlank(lead.getPhone()) ? lead.getPhone() : waUser));
        row.put("channelIdLabel", "facebook".equals(channel) || "messenger".equals(channel) ? "Messenger ID"
                : "instagram".equals(channel) ? "Instagram ID" : "Contact");
        row.put("channel", channel == null ? "" : channel);
        row.put("topic", scrub(topic == null ? "" : topic));
        row.put("at", at == null ? "" : at.toString());
        row.put("stage", stage);
        // Session key for staff click-through to the Chatbot inbox; never an IC.
        row.put("leadKey", waUser == null ? "" : waUser);
        return row;
    }

    private static String searchable(Map<String, Object> row) {
        return (row.get("name") + " " + row.get("contactMasked") + " " + row.get("channel")
                + " " + row.get("topic") + " " + row.get("stage"))
                .toLowerCase(java.util.Locale.ROOT);
    }

    private static String stageOf(String step) {
        if ("AWARE".equals(step)) return "TOFU";
        if ("ENGAGE".equals(step) || "INTEREST".equals(step)) return "MOFU";
        if ("BOOKING".equals(step) || "CONVERTED".equals(step)) return "BOFU";
        if ("REFERRAL_LEADS".equals(step)) return "ADVOCACY";
        return "POST";
    }

    private static boolean notBlank(String value) {
        return value != null && value.trim().length() > 0;
    }

    /** Mask phone/PSID-like contacts: keep only the last 4 characters. */
    static String maskContact(String value) {
        if (!notBlank(value)) {
            return "";
        }
        String v = value.trim();
        int colon = v.indexOf(':');
        if (colon >= 0) {
            v = v.substring(colon + 1);
        }
        if (v.length() <= 4) {
            return "••••";
        }
        return "••••" + v.substring(v.length() - 4);
    }

    /** Strip Malaysian IC patterns from free text before it leaves the API. */
    static String scrub(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("\\b\\d{6}-\\d{2}-\\d{4}\\b", "••••••-••-••••")
                .replaceAll("\\b\\d{12}\\b", "••••••••••••");
    }

    /** Refresh button: force insights pull now, then return the updated view. */
    public Map<String, Object> refreshInsights(String tenantCode) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        channelConnectService.refreshInsights(tenant.getId());
        return view(tenantCode);
    }

    @Transactional
    public Map<String, Object> selectTemplate(String tenantCode, String templateId) {
        if (templateName(templateId) == null) {
            throw new IllegalArgumentException("Unknown template.");
        }
        Tenant tenant = tenantService.requireByCode(tenantCode);
        tenant.setIndustryTemplate(templateId);
        tenantRepository.save(tenant);
        return view(tenantCode);
    }

    /**
     * mode "ai" (default): real LLM generation from industry, knowledge,
     * metrics and funnel counts; staff prompt is optional direction.
     * mode "staff": save the staff text verbatim as a note.
     */
    @Transactional
    public Map<String, Object> addStrategy(String tenantCode, String stage, String prompt, String mode) {
        if (!knownStage(stage)) {
            throw new IllegalArgumentException("Unknown stage.");
        }
        String direction = prompt == null ? "" : prompt.trim();
        if (direction.length() > 2000) {
            throw new IllegalArgumentException("Prompt is too long.");
        }
        Tenant tenant = tenantService.requireByCode(tenantCode);
        ArrayNode items = readItems(tenant);
        ObjectNode item = objectMapper.createObjectNode();
        StrategyEvidenceService.Evidence evidence = null;
        item.put("id", UUID.randomUUID().toString());
        item.put("createdAt", Instant.now().toString());
        item.put("stage", stage);
        item.put("template", tenant.getIndustryTemplate());
        if ("staff".equals(mode)) {
            if (direction.isEmpty()) {
                throw new IllegalArgumentException("Prompt is required for a staff note.");
            }
            item.put("title", titleFrom(direction));
            item.put("prompt", direction);
            item.put("source", "STAFF");
        } else {
            evidence = strategyEvidenceService.build(tenant);
            String generated = generateWithLlm(tenant, stage, direction, evidence);
            ArrayNode basedOn = objectMapper.createArrayNode();
            for (String sourceId : evidence.availableIds) {
                basedOn.add(sourceId);
            }
            item.set("basedOn", basedOn);
            String[] parts = splitTitle(generated);
            item.put("title", parts[0]);
            item.put("prompt", parts[1]);
            item.put("source", "AI");
            if (!direction.isEmpty()) {
                item.put("direction", direction);
            }
        }
        items.add(item);
        tenant.setFunnelStrategies(items.toString());
        tenantRepository.save(tenant);
        return buildView(tenant, evidence);
    }

    @Transactional
    public Map<String, Object> addStrategy(String tenantCode, String stage, String prompt) {
        return addStrategy(tenantCode, stage, prompt, "ai");
    }

    @Transactional
    public Map<String, Object> updateStrategy(String tenantCode, String id, String title, String body) {
        if (body == null || body.trim().isEmpty()) {
            throw new IllegalArgumentException("Strategy text is required.");
        }
        if (body.trim().length() > 8000) {
            throw new IllegalArgumentException("Strategy text is too long.");
        }
        Tenant tenant = tenantService.requireByCode(tenantCode);
        ArrayNode items = readItems(tenant);
        boolean found = false;
        for (JsonNode node : items) {
            if (node instanceof ObjectNode && id != null && id.equals(node.path("id").asText(""))) {
                ObjectNode item = (ObjectNode) node;
                item.put("title", title == null || title.trim().isEmpty() ? titleFrom(body) : title.trim());
                item.put("prompt", body.trim());
                found = true;
            }
        }
        if (!found) {
            throw new IllegalArgumentException("Strategy not found.");
        }
        tenant.setFunnelStrategies(items.toString());
        tenantRepository.save(tenant);
        return view(tenantCode);
    }

    @Transactional
    public Map<String, Object> deleteStrategy(String tenantCode, String id) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        ArrayNode items = readItems(tenant);
        ArrayNode kept = objectMapper.createArrayNode();
        boolean found = false;
        for (JsonNode node : items) {
            if (id != null && id.equals(node.path("id").asText(""))) {
                found = true;
            } else {
                kept.add(node);
            }
        }
        if (!found) {
            throw new IllegalArgumentException("Strategy not found.");
        }
        tenant.setFunnelStrategies(kept.toString());
        tenantRepository.save(tenant);
        return view(tenantCode);
    }

    private String generateWithLlm(Tenant tenant, String stage, String direction,
                                   StrategyEvidenceService.Evidence evidence) {
        Map<String, Object> current = buildView(tenant, evidence);
        StringBuilder user = new StringBuilder();
        user.append("Business industry: ").append(templateName(tenant.getIndustryTemplate())).append("\n");
        user.append("Funnel stage: ").append(stageLabel(stage)).append("\n");
        user.append("Internal funnel counts:\n");
        Object stagesObj = current.get("stages");
        if (stagesObj instanceof List) {
            for (Object rowObj : (List) stagesObj) {
                Map row = (Map) rowObj;
                user.append("- ").append(row.get("id")).append(": ").append(row.get("total"));
                if ("TOFU".equals(row.get("id"))) {
                    user.append(" (channel reach ").append(row.get("reach"))
                            .append(", engagement rate ").append(row.get("ctr")).append(")");
                }
                user.append("\n");
            }
        }
        user.append("Channel insights status:\n");
        Object insightsObj = current.get("channelInsights");
        if (insightsObj instanceof List) {
            for (Object rowObj : (List) insightsObj) {
                Map row = (Map) rowObj;
                user.append("- ").append(row.get("platform")).append(" ").append(row.get("accountName"))
                        .append(": ").append(row.get("status"))
                        .append(", reach ").append(row.get("reach"))
                        .append(", period ").append(row.get("period")).append("\n");
            }
        }
        if (evidence != null && !evidence.promptSection.isEmpty()) {
            user.append("Real company data (cite these exact numbers in your actions; "
                    + "never invent numbers that are not here):\n");
            user.append(evidence.promptSection).append("\n");
        }
        List<String> missing = new ArrayList<String>();
        if (evidence != null) {
            for (Map<String, Object> sourceRow : evidence.sources) {
                if (!Boolean.TRUE.equals(sourceRow.get("available"))) {
                    missing.add(sourceRow.get("label") + " (" + sourceRow.get("hint") + ")");
                }
            }
        }
        if (!missing.isEmpty()) {
            user.append("Data sources NOT available yet (do not guess their numbers; "
                    + "briefly name the enable step if relevant): ")
                    .append(String.join("; ", missing)).append("\n");
        }
        user.append("Business knowledge (use only these facts, never invent prices or offers):\n");
        int budget = 3000;
        for (KnowledgeChunk chunk : knowledgeChunkRepository.findByTenantId(tenant.getId())) {
            if (budget <= 0) {
                break;
            }
            String text = ((chunk.getTitle() == null ? "" : chunk.getTitle()) + ": "
                    + (chunk.getContent() == null ? "" : chunk.getContent())).trim();
            if (text.length() > 400) {
                text = text.substring(0, 400);
            }
            if (!text.isEmpty()) {
                user.append("- ").append(text).append("\n");
                budget -= text.length();
            }
        }
        if (!direction.isEmpty()) {
            user.append("Staff direction: ").append(direction).append("\n");
        }
        String system = "You are a marketing strategist for Malaysian businesses. "
                + "Write one practical funnel-stage strategy grounded in the real company data given. "
                + "First line: a short title (max 80 chars). "
                + "Then: Goal, then 3-5 prioritised actions — each action must cite the evidence "
                + "number behind it (e.g. 'skin clinic jb: 82 impressions, 3 clicks, position 8.0 "
                + "→ build a JB landing page') and span the relevant areas among SEO, GEO (AI answer "
                + "visibility), Google Business Profile, social (Facebook/Instagram insights), content, campaigns and booking conversion. "
                + "End with KPI to watch and a 7-day next step. Use only facts given; never invent "
                + "prices, promotions, results or numbers. If a data source is missing, do not guess "
                + "it — name the one enable step. Include one ad suggestion (format, objective, "
                + "audience, creative angle) grounded in the Ads evidence when given (best/worst campaign, ad set and ad, cost per result, reach, frequency, CPM, CPC, CTR, objective, delivery, budget and schedule) plus top content/formats/audience; recommend scale only proven winners, pause/fix high-cost or zero-result spend, refresh creative for high frequency/low CTR, tighten audience/placements for high CPM/CPC; "
                + "suggestion only — never claim an ad was created or money spent, creating ads "
                + "needs owner approval in Marketing → Manage ads, never auto-spend. "
                + "If a metric is 0 or a channel is not connected, "
                + "say what to fix first. Keep it under 450 words.";
        OpenAiClientService.LlmResult result = llmChatService.chatRoutedDifficulty(tenant, system,
                user.toString(), null, "funnel strategy " + stage, null, LlmChatService.DIFFICULTY_COMPLEX);
        if (result == null || result.isError() || result.getContent() == null
                || result.getContent().trim().isEmpty()) {
            String detail = result == null || result.getContent() == null ? "" : result.getContent().trim();
            throw new IllegalArgumentException("AI generation failed"
                    + (detail.isEmpty() ? ". Check the model connection and try again." : ": " + detail));
        }
        ChatLog log = new ChatLog();
        log.setTenantId(tenant.getId());
        log.setWaUser("system:funnel-strategy");
        log.setQuestion("Funnel Builder strategy " + stage + (direction.isEmpty() ? "" : ": " + direction));
        log.setAnswer(result.getContent().trim());
        log.setTokensUsed(result.getTokens());
        log.setIntent("funnel_strategy");
        log.setOutcome("answered");
        log.setReplyModel(result.getProvider());
        log.setKeySource(result.getKeySource());
        chatLogRepository.save(log);
        return result.getContent().trim();
    }

    static String[] splitTitle(String generated) {
        String text = generated.trim();
        int nl = text.indexOf('\n');
        if (nl > 0) {
            String first = text.substring(0, nl).replaceAll("^#+\\s*", "").replaceAll("^\\*\\*|\\*\\*$", "").trim();
            String rest = text.substring(nl + 1).trim();
            if (!first.isEmpty() && first.length() <= 120 && !rest.isEmpty()) {
                return new String[]{first, rest};
            }
        }
        return new String[]{titleFrom(text), text};
    }

    private static String stageLabel(String stage) {
        if ("TOFU".equals(stage)) return "TOFU Awareness (strangers first see the business)";
        if ("MOFU".equals(stage)) return "MOFU Consideration (interested, comparing, enquiring)";
        if ("BOFU".equals(stage)) return "BOFU Decision (ready to book or buy)";
        if ("POST".equals(stage)) return "Post-Sale Retention (repeat visits, stamp cards)";
        return "Advocacy Referral (reviews, referrals, shares)";
    }

    private static Map<String, Object> event(String step, long count) {
        Map<String, Object> event = new LinkedHashMap<String, Object>();
        event.put("step", step);
        event.put("count", Long.valueOf(count));
        return event;
    }

    private static List<Map<String, Object>> channelInsights(List<CompanyChannel> linked) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (CompanyChannel channel : linked) {
            if (!channel.hasLogin()) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("platform", channel.getPlatform());
            row.put("accountName", channel.getAccountName() == null ? "" : channel.getAccountName());
            String insightsStatus = channel.getInsightsStatus() == null ? "pending" : channel.getInsightsStatus();
            long reach = channel.getReachCount() == null ? 0L : channel.getReachCount().longValue();
            long impressions = channel.getImpressionCount() == null ? 0L : channel.getImpressionCount().longValue();
            // Optional-metric failures (viewsBreakdown/postInsights) must not
            // mark the whole channel unavailable when reach/views synced.
            if ("partial".equals(insightsStatus) && (reach > 0 || impressions > 0)) {
                insightsStatus = "ok";
            }
            row.put("status", insightsStatus);
            row.put("error", cleanInsightsError(channel.getInsightsError()));
            row.put("period", channel.getInsightsPeriod() == null ? "" : channel.getInsightsPeriod());
            row.put("reach", Long.valueOf(channel.getReachCount() == null ? 0L : channel.getReachCount().longValue()));
            row.put("impressions", Long.valueOf(channel.getImpressionCount() == null ? 0L : channel.getImpressionCount().longValue()));
            row.put("clicks", Long.valueOf(channel.getClickCount() == null ? 0L : channel.getClickCount().longValue()));
            row.put("spend", Double.valueOf(channel.getSpendAmount() == null ? 0D : channel.getSpendAmount().doubleValue()));
            row.put("syncedAt", channel.getSyncedAt() == null ? "" : channel.getSyncedAt().toString());
            row.put("grantedScopes", channel.getGrantedScopes() == null ? "" : channel.getGrantedScopes());
            rows.add(row);
        }
        return rows;
    }

    /** Legacy stored errors may embed raw Meta diagnostics; never surface them. */
    static String cleanInsightsError(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        if (raw.startsWith("Some metrics could not sync")
                || raw.contains("viewsBreakdown") || raw.contains("postInsights")
                || raw.contains("is_from_ads") || raw.contains("page_media_view")) {
            return "Total views are available; Meta did not return the organic vs ads split for this Page yet.";
        }
        return raw;
    }

    private List<Map<String, Object>> readStrategies(Tenant tenant) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        ArrayNode items = readItems(tenant);
        // Backfill once: legacy strategies stored before createdAt existed have
        // no generation timestamp anywhere (tenant row has no updated_at), so
        // stamp them at first load after this deploy, persist, and flag
        // createdAtBackfilled so the UI can label the date honestly.
        Instant backfillAt = Instant.now();
        boolean backfilledAny = false;
        for (JsonNode node : items) {
            if (node instanceof ObjectNode
                    && parseInstant(node.path("createdAt").asText("")) == null) {
                ((ObjectNode) node).put("createdAt", backfillAt.toString());
                ((ObjectNode) node).put("createdAtBackfilled", true);
                backfilledAny = true;
            }
        }
        if (backfilledAny) {
            tenant.setFunnelStrategies(items.toString());
            tenantRepository.save(tenant);
        }
        for (JsonNode node : items) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("stage", node.path("stage").asText(""));
            row.put("template", node.path("template").asText("beauty"));
            row.put("title", node.path("title").asText(""));
            row.put("prompt", node.path("prompt").asText(""));
            row.put("id", node.path("id").asText(""));
            String source = node.path("source").asText("STAFF");
            row.put("source", source.isEmpty() ? "STAFF" : source);
            List<String> basedOn = new ArrayList<String>();
            JsonNode basedOnNode = node.path("basedOn");
            if (basedOnNode.isArray()) {
                for (JsonNode entry : basedOnNode) {
                    basedOn.add(entry.asText(""));
                }
            }
            row.put("basedOn", basedOn);
            row.put("createdAt", node.path("createdAt").asText(""));
            row.put("createdAtBackfilled", Boolean.valueOf(node.path("createdAtBackfilled").asBoolean(false)));
            row.put("_idx", Integer.valueOf(rows.size()));
            rows.add(row);
        }
        // Newest first; backfilled legacy rows share one timestamp, reverse-insertion order breaks ties.
        Collections.sort(rows, new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                Instant ai = parseInstant(String.valueOf(a.get("createdAt")));
                Instant bi = parseInstant(String.valueOf(b.get("createdAt")));
                if (ai != null && bi != null && !ai.equals(bi)) return bi.compareTo(ai);
                if (ai != null && bi == null) return -1;
                if (ai == null && bi != null) return 1;
                return ((Integer) b.get("_idx")).compareTo((Integer) a.get("_idx"));
            }
        });
        for (Map<String, Object> row : rows) row.remove("_idx");
        return rows;
    }

    private static Instant parseInstant(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        try { return Instant.parse(value.trim()); } catch (Exception ignored) { return null; }
    }

    private ArrayNode readItems(Tenant tenant) {
        String raw = tenant.getFunnelStrategies();
        if (raw == null || raw.trim().isEmpty()) {
            return objectMapper.createArrayNode();
        }
        try {
            JsonNode node = objectMapper.readTree(raw);
            if (node instanceof ArrayNode) {
                return (ArrayNode) node;
            }
        } catch (Exception ignored) {
            return objectMapper.createArrayNode();
        }
        return objectMapper.createArrayNode();
    }

    private static List<Map<String, Object>> channels(List<CompanyChannel> linked, Tenant tenant) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        String phone = tenant.getMetaPhoneNumberId() == null ? "" : tenant.getMetaPhoneNumberId().trim();
        boolean whatsapp = phone.length() > 0 && !"changeme".equalsIgnoreCase(phone);
        rows.add(channel("whatsapp", whatsapp, whatsapp ? phone : "", false));
        rows.add(channel("facebook", connected(linked, "facebook"), accountName(linked, "facebook"), true));
        rows.add(channel("instagram", connected(linked, "instagram"), accountName(linked, "instagram"), true));
        rows.add(channel("tiktok", connected(linked, "tiktok"), accountName(linked, "tiktok"), true));
        rows.add(channel("xhs", connected(linked, "xhs"), accountName(linked, "xhs"), true));
        rows.add(channel("telegram", connected(linked, "telegram"), accountName(linked, "telegram"), false));
        rows.add(channel("linkedin", connected(linked, "linkedin"), accountName(linked, "linkedin"), true));
        rows.add(channel("youtube", connected(linked, "youtube-shorts"), accountName(linked, "youtube-shorts"), false));
        rows.add(channel("google-business", connected(linked, "google-business"), accountName(linked, "google-business"), true));
        return rows;
    }

    private static Map<String, Object> channel(String id, boolean active, String accountName, boolean connectable) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", id);
        row.put("active", Boolean.valueOf(active));
        row.put("accountName", accountName);
        row.put("connectable", Boolean.valueOf(connectable));
        return row;
    }

    private static boolean connected(List<CompanyChannel> linked, String platform) {
        for (CompanyChannel row : linked) {
            if (platform.equals(row.getPlatform()) && row.hasLogin()) {
                return true;
            }
        }
        return false;
    }

    private static String accountName(List<CompanyChannel> linked, String platform) {
        for (CompanyChannel row : linked) {
            if (platform.equals(row.getPlatform()) && row.getAccountName() != null && row.getAccountName().length() > 0) {
                return row.getAccountName();
            }
        }
        return "";
    }

    private static String templateName(String id) {
        return IndustryCatalog.name(id);
    }

    private static boolean knownStage(String stage) {
        for (String[] row : STAGES) {
            if (row[0].equals(stage)) {
                return true;
            }
        }
        return false;
    }

    private static String titleFrom(String prompt) {
        String one = prompt.trim().replaceAll("\\s+", " ");
        if (one.length() <= 80) {
            return one;
        }
        return one.substring(0, 77) + "...";
    }

    private static long count(Map<String, Object> summary, String step) {
        Object counts = summary.get("counts");
        if (!(counts instanceof Map)) {
            return 0L;
        }
        Object value = ((Map) counts).get(step);
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return 0L;
    }
}
