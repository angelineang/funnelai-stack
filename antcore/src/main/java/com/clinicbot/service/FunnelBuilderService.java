package com.clinicbot.service;

import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.KnowledgeChunkRepository;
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

    public FunnelBuilderService(TenantService tenantService,
                                TenantRepository tenantRepository,
                                KnowledgeChunkRepository knowledgeChunkRepository,
                                FunnelTrackingService funnelTrackingService,
                                ChannelConnectService channelConnectService,
                                ObjectMapper objectMapper) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.funnelTrackingService = funnelTrackingService;
        this.channelConnectService = channelConnectService;
        this.objectMapper = objectMapper;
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
            if (channel.hasLogin() && channel.getAccountName() != null && channel.getAccountName().length() > 0) {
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

        List<Map<String, Object>> stages = new ArrayList<Map<String, Object>>();
        for (String[] stage : STAGES) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", stage[0]);
            List<Map<String, Object>> events = new ArrayList<Map<String, Object>>();
            boolean recorded = stage[1].length() > 0;
            if (recorded) {
                String[] steps = stage[1].split(",");
                for (String step : steps) {
                    Map<String, Object> event = new LinkedHashMap<String, Object>();
                    event.put("step", step);
                    event.put("count", Long.valueOf(count(summary, step)));
                    events.add(event);
                }
            }
            row.put("recorded", Boolean.valueOf(recorded));
            row.put("events", events);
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
        out.put("channelSource", sources.toString());
        return out;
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

    @Transactional
    public Map<String, Object> addStrategy(String tenantCode, String stage, String prompt) {
        if (!knownStage(stage)) {
            throw new IllegalArgumentException("Unknown stage.");
        }
        if (prompt == null || prompt.trim().isEmpty()) {
            throw new IllegalArgumentException("Prompt is required.");
        }
        String text = prompt.trim();
        if (text.length() > 2000) {
            throw new IllegalArgumentException("Prompt is too long.");
        }
        Tenant tenant = tenantService.requireByCode(tenantCode);
        ArrayNode items = readItems(tenant);
        ObjectNode item = objectMapper.createObjectNode();
        item.put("stage", stage);
        item.put("template", tenant.getIndustryTemplate());
        item.put("title", titleFrom(text));
        item.put("prompt", text);
        item.put("source", "STAFF");
        items.add(item);
        tenant.setFunnelStrategies(items.toString());
        tenantRepository.save(tenant);
        return view(tenantCode);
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
            row.put("source", "STAFF");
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
