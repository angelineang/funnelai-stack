package com.clinicbot.service;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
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

    public FunnelBuilderService(TenantService tenantService,
                                TenantRepository tenantRepository,
                                KnowledgeChunkRepository knowledgeChunkRepository,
                                FunnelTrackingService funnelTrackingService,
                                ChannelConnectService channelConnectService,
                                ObjectMapper objectMapper,
                                LlmChatService llmChatService,
                                LeadRepository leadRepository,
                                ChatLogRepository chatLogRepository) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.funnelTrackingService = funnelTrackingService;
        this.channelConnectService = channelConnectService;
        this.objectMapper = objectMapper;
        this.llmChatService = llmChatService;
        this.leadRepository = leadRepository;
        this.chatLogRepository = chatLogRepository;
    }

    public Map<String, Object> view(String tenantCode) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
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
        return out;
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
        item.put("id", UUID.randomUUID().toString());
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
            String generated = generateWithLlm(tenant, stage, direction);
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
        return view(tenantCode);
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

    private String generateWithLlm(Tenant tenant, String stage, String direction) {
        Map<String, Object> current = view(tenant.getCode());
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
                + "Write one practical funnel-stage strategy. First line: a short title (max 80 chars). "
                + "Then: Goal, 3-5 concrete actions with content ideas for WhatsApp/Facebook/Instagram, "
                + "KPI to watch, and a 7-day next step. Use only facts given; never invent prices, "
                + "promotions, or results. If a metric is 0 or a channel is not connected, say what to fix first. "
                + "Keep it under 350 words.";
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
        log.setQuestion("Funnel Builder strategy " + stage + (direction.isEmpty() ? "" : ": " + direction));
        log.setAnswer(result.getContent().trim());
        log.setTokensUsed(result.getTokens());
        log.setIntent("funnel_strategy");
        log.setOutcome("answered");
        log.setReplyModel(result.getProvider());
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
            row.put("status", channel.getInsightsStatus() == null ? "pending" : channel.getInsightsStatus());
            row.put("error", channel.getInsightsError() == null ? "" : channel.getInsightsError());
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

    private List<Map<String, Object>> readStrategies(Tenant tenant) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        ArrayNode items = readItems(tenant);
        for (JsonNode node : items) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("stage", node.path("stage").asText(""));
            row.put("template", node.path("template").asText("beauty"));
            row.put("title", node.path("title").asText(""));
            row.put("prompt", node.path("prompt").asText(""));
            row.put("id", node.path("id").asText(""));
            String source = node.path("source").asText("STAFF");
            row.put("source", source.isEmpty() ? "STAFF" : source);
            rows.add(row);
        }
        return rows;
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
