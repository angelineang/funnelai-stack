package com.clinicbot.service;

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

    private static final String[][] TEMPLATES = {
            {"beauty", "Beauty & Wellness"},
            {"fnb", "F&B / Restaurant"},
            {"healthcare", "Healthcare / Dental"},
            {"education", "Education / Tuition"},
            {"realestate", "Real Estate"},
            {"ecommerce", "E-commerce"},
            {"automotive", "Automotive"},
            {"professional", "Professional Services"}
    };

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
    private final ObjectMapper objectMapper;

    public FunnelBuilderService(TenantService tenantService,
                                TenantRepository tenantRepository,
                                KnowledgeChunkRepository knowledgeChunkRepository,
                                FunnelTrackingService funnelTrackingService,
                                ObjectMapper objectMapper) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.funnelTrackingService = funnelTrackingService;
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> view(String tenantCode) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        String template = tenant.getIndustryTemplate();
        boolean loaded = "beauty".equals(template);
        Map<String, Object> summary = funnelTrackingService.summary(tenant.getId(), "en");

        List<Map<String, Object>> templates = new ArrayList<Map<String, Object>>();
        for (String[] row : TEMPLATES) {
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
            row.put("reach", Integer.valueOf(0));
            row.put("ctr", Integer.valueOf(0));
            row.put("cost", Integer.valueOf(0));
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
        out.put("channels", channels());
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

    private static List<Map<String, Object>> channels() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        rows.add(channel("whatsapp", true));
        rows.add(channel("facebook", true));
        rows.add(channel("instagram", true));
        rows.add(channel("tiktok", false));
        rows.add(channel("xhs", false));
        rows.add(channel("telegram", false));
        rows.add(channel("linkedin", false));
        rows.add(channel("youtube", false));
        rows.add(channel("google-business", false));
        return rows;
    }

    private static Map<String, Object> channel(String id, boolean active) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", id);
        row.put("active", Boolean.valueOf(active));
        return row;
    }

    private static String templateName(String id) {
        if (id == null) {
            return null;
        }
        for (String[] row : TEMPLATES) {
            if (row[0].equals(id)) {
                return row[1];
            }
        }
        return null;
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
