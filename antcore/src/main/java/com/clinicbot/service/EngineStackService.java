package com.clinicbot.service;

import com.clinicbot.config.OpenAiProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class EngineStackService {

    private static final String[][] ROLES = {
            {"brain", "llm", "Main AI brain", "Company strategy and answers"},
            {"chat", "llm", "Chat & conversation", "WhatsApp, comments, and DMs"},
            {"video", "video", "Video generation", "Short videos for posts"},
            {"copy", "llm", "Marketing & copy", "Posts and campaign text"},
            {"voice", "voice", "Voice & audio", "Spoken replies"},
            {"seo", "llm", "SEO & content", "Knowledge answers and page text"}
    };

    private final TenantRepository tenantRepository;
    private final TenantService tenantService;
    private final OpenAiClientService openAiClientService;
    private final OpenAiProperties openAiProperties;
    private final ObjectMapper objectMapper;

    public EngineStackService(TenantRepository tenantRepository,
                              TenantService tenantService,
                              OpenAiClientService openAiClientService,
                              OpenAiProperties openAiProperties,
                              ObjectMapper objectMapper) {
        this.tenantRepository = tenantRepository;
        this.tenantService = tenantService;
        this.openAiClientService = openAiClientService;
        this.openAiProperties = openAiProperties;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public Map<String, Object> stack(String tenantCode) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        ObjectNode saved = readStack(tenant);
        boolean platformOn = openAiLive();
        List<Map<String, Object>> engines = catalog(platformOn);
        Map<String, Map<String, Object>> byId = index(engines);
        if (saved.size() == 0) {
            saved = defaultStack(platformOn);
            tenant.setEngineStack(saved.toString());
            tenant.setLlmModel(openAiProperties.getChatModel());
            tenantRepository.save(tenant);
        }
        List<Map<String, Object>> roles = new ArrayList<Map<String, Object>>();
        for (String[] role : ROLES) {
            String engineId = saved.path(role[0]).asText("");
            Map<String, Object> engine = byId.get(engineId);
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", role[0]);
            row.put("group", role[1]);
            row.put("label", role[2]);
            row.put("blurb", role[3]);
            row.put("engineId", engine == null ? "" : engineId);
            row.put("engineName", engine == null ? "" : engine.get("name"));
            roles.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("provider", openAiClientService.provider());
        out.put("chatModel", openAiProperties.getChatModel());
        out.put("roles", roles);
        out.put("engines", engines);
        return out;
    }

    @Transactional
    public Map<String, Object> assign(String tenantCode, String roleId, String engineId) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        String[] role = role(roleId);
        if (role == null) {
            throw new IllegalArgumentException("Unknown stack role.");
        }
        boolean platformOn = openAiLive();
        Map<String, Object> engine = index(catalog(platformOn)).get(engineId);
        if (engine == null || !role[1].equals(engine.get("group"))) {
            throw new IllegalArgumentException("That engine does not fit this layer.");
        }
        if (!Boolean.TRUE.equals(engine.get("connected"))) {
            throw new IllegalArgumentException("That engine is not connected.");
        }
        ObjectNode saved = readStack(tenant);
        if (saved.size() == 0) {
            saved = defaultStack(platformOn);
        }
        saved.put(roleId, engineId);
        tenant.setEngineStack(saved.toString());
        if ("brain".equals(roleId)) {
            tenant.setLlmModel(openAiProperties.getChatModel());
        }
        tenantRepository.save(tenant);
        return stack(tenantCode);
    }

    private List<Map<String, Object>> catalog(boolean platformOn) {
        String model = openAiProperties.getChatModel();
        List<Map<String, Object>> engines = new ArrayList<Map<String, Object>>();
        engines.add(engine("openai", "ChatGPT / GPT-4o", "OpenAI", "llm", platformOn,
                platformOn ? "Live model " + model : "Key is not stored yet."));
        engines.add(engine("claude", "Claude", "Anthropic", "llm", false, "Key is not stored yet."));
        engines.add(engine("gemini", "Gemini", "Google", "llm", false, "Key is not stored yet."));
        engines.add(engine("deepseek", "DeepSeek", "DeepSeek", "llm", false, "Key is not stored yet."));
        engines.add(engine("qwen", "Qwen", "Alibaba", "llm", false, "Key is not stored yet."));
        engines.add(engine("llama", "Llama", "Meta", "llm", false, "Key is not stored yet."));
        engines.add(engine("veo", "Google Veo", "Google", "video", false, "Key is not stored yet."));
        engines.add(engine("runway", "Runway", "Runway", "video", false, "Key is not stored yet."));
        engines.add(engine("kling", "Kling", "Kuaishou", "video", false, "Key is not stored yet."));
        engines.add(engine("sora", "Sora", "OpenAI", "video", false, "Key is not stored yet."));
        engines.add(engine("eleven", "ElevenLabs", "ElevenLabs", "voice", false, "Key is not stored yet."));
        engines.add(engine("openai-tts", "OpenAI TTS", "OpenAI", "voice", false, "Key is not stored yet."));
        engines.add(engine("google-tts", "Google Cloud TTS", "Google", "voice", false, "Key is not stored yet."));
        return engines;
    }

    private boolean openAiLive() {
        String provider = openAiClientService.provider();
        return "OPENAI".equals(provider) || "AZURE".equals(provider);
    }

    private static Map<String, Object> engine(String id, String name, String vendor, String group,
                                              boolean connected, String note) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", id);
        row.put("name", name);
        row.put("vendor", vendor);
        row.put("group", group);
        row.put("connected", connected);
        row.put("note", note);
        return row;
    }

    private static Map<String, Map<String, Object>> index(List<Map<String, Object>> engines) {
        Map<String, Map<String, Object>> byId = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> engine : engines) {
            byId.put(String.valueOf(engine.get("id")), engine);
        }
        return byId;
    }

    private ObjectNode defaultStack(boolean platformOn) {
        ObjectNode node = objectMapper.createObjectNode();
        String llm = platformOn ? "openai" : "";
        node.put("brain", llm);
        node.put("chat", llm);
        node.put("copy", llm);
        node.put("seo", llm);
        node.put("video", "");
        node.put("voice", "");
        return node;
    }

    private ObjectNode readStack(Tenant tenant) {
        if (tenant.getEngineStack() == null || tenant.getEngineStack().trim().isEmpty()) {
            return objectMapper.createObjectNode();
        }
        try {
            JsonNode node = objectMapper.readTree(tenant.getEngineStack());
            if (node instanceof ObjectNode) {
                return (ObjectNode) node;
            }
        } catch (Exception ignored) {
            return objectMapper.createObjectNode();
        }
        return objectMapper.createObjectNode();
    }

    private static String[] role(String roleId) {
        for (String[] role : ROLES) {
            if (role[0].equals(roleId)) {
                return role;
            }
        }
        return null;
    }
}
