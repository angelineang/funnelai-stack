package com.clinicbot.service;

import com.clinicbot.config.AnthropicProperties;
import com.clinicbot.config.AppProperties;
import com.clinicbot.config.DeepSeekProperties;
import com.clinicbot.config.GeminiProperties;
import com.clinicbot.config.LlamaProperties;
import com.clinicbot.config.OpenAiProperties;
import com.clinicbot.config.QwenProperties;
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
    private final AppProperties appProperties;
    private final AnthropicProperties anthropicProperties;
    private final GeminiProperties geminiProperties;
    private final DeepSeekProperties deepSeekProperties;
    private final LlamaProperties llamaProperties;
    private final QwenProperties qwenProperties;

    public EngineStackService(TenantRepository tenantRepository,
                              TenantService tenantService,
                              OpenAiClientService openAiClientService,
                              OpenAiProperties openAiProperties,
                              ObjectMapper objectMapper,
                              AppProperties appProperties,
                              AnthropicProperties anthropicProperties,
                              GeminiProperties geminiProperties,
                              DeepSeekProperties deepSeekProperties,
                              LlamaProperties llamaProperties,
                              QwenProperties qwenProperties) {
        this.tenantRepository = tenantRepository;
        this.tenantService = tenantService;
        this.openAiClientService = openAiClientService;
        this.openAiProperties = openAiProperties;
        this.objectMapper = objectMapper;
        this.appProperties = appProperties;
        this.anthropicProperties = anthropicProperties;
        this.geminiProperties = geminiProperties;
        this.deepSeekProperties = deepSeekProperties;
        this.llamaProperties = llamaProperties;
        this.qwenProperties = qwenProperties;
    }

    /**
     * Customer answers follow Chat when it is Claude, Gemini, DeepSeek, Qwen, or Llama, otherwise Brain.
     * openai or blank on both roles stays on the OpenAI chat client.
     */
    public String completionEngine(Tenant tenant) {
        ObjectNode saved = tenant == null ? objectMapper.createObjectNode() : readStack(tenant);
        String chat = saved.path("chat").asText("").trim();
        String brain = saved.path("brain").asText("").trim();
        if (isProviderEngine(chat)) {
            return chat;
        }
        if (isProviderEngine(brain)) {
            return brain;
        }
        if (chat.isEmpty() || "openai".equals(chat)) {
            return "openai";
        }
        return chat;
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
        if ("brain".equals(roleId) || "chat".equals(roleId)) {
            tenant.setLlmModel(storedModel(engineId));
        }
        tenantRepository.save(tenant);
        return stack(tenantCode);
    }

    private List<Map<String, Object>> catalog(boolean platformOn) {
        String model = openAiProperties.getChatModel();
        boolean mockOn = appProperties.getMockAi().isEnabled();
        boolean claudeOn = !mockOn && hasText(anthropicProperties.getApiKey());
        boolean geminiOn = !mockOn && hasText(geminiProperties.getApiKey());
        boolean deepseekOn = !mockOn && hasText(deepSeekProperties.getApiKey());
        boolean llamaOn = !mockOn && hasText(llamaProperties.getApiKey());
        boolean qwenOn = !mockOn && hasText(qwenProperties.getApiKey());
        List<Map<String, Object>> engines = new ArrayList<Map<String, Object>>();
        engines.add(engine("openai", "ChatGPT / GPT-4o", "OpenAI", "llm", platformOn,
                platformOn ? "Live model " + model : "Key is not stored yet."));
        engines.add(engine("claude", "Claude", "Anthropic", "llm", claudeOn, claudeOn
                ? "Live model " + anthropicProperties.getModel()
                : disconnectNote(mockOn)));
        engines.add(engine("gemini", "Gemini", "Google", "llm", geminiOn, geminiOn
                ? "Live model " + geminiProperties.getModel()
                : disconnectNote(mockOn)));
        engines.add(engine("deepseek", "DeepSeek", "DeepSeek", "llm", deepseekOn, deepseekOn
                ? "Live model " + deepSeekProperties.getModel()
                : disconnectNote(mockOn)));
        engines.add(engine("qwen", "Qwen", "Alibaba", "llm", qwenOn, qwenOn
                ? "Live model " + qwenProperties.getModel()
                : disconnectNote(mockOn)));
        engines.add(engine("llama", "Llama", "Meta", "llm", llamaOn, llamaOn
                ? "Live model " + llamaProperties.getModel()
                : disconnectNote(mockOn)));
        engines.add(engine("gemini-omni-1.2-flash", "Gemini Omni 1.2 Flash", "Google", "video", false, "Key is not stored yet."));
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

    private String storedModel(String engineId) {
        String model = openAiProperties.getChatModel();
        if ("claude".equals(engineId)) {
            model = anthropicProperties.getModel();
        } else if ("gemini".equals(engineId)) {
            model = geminiProperties.getModel();
        } else if ("deepseek".equals(engineId)) {
            model = deepSeekProperties.getModel();
        } else if ("qwen".equals(engineId)) {
            model = qwenProperties.getModel();
        } else if ("llama".equals(engineId)) {
            model = llamaProperties.getModel();
        }
        if (model == null) {
            return "";
        }
        String trimmed = model.trim();
        if (trimmed.length() > 64) {
            return trimmed.substring(0, 64);
        }
        return trimmed;
    }

    private static String disconnectNote(boolean mockOn) {
        if (mockOn) {
            return "Mock AI is on, so this engine stays disconnected.";
        }
        return "The server key is missing.";
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static boolean isProviderEngine(String engineId) {
        return "claude".equals(engineId) || "gemini".equals(engineId) || "deepseek".equals(engineId)
                || "qwen".equals(engineId) || "llama".equals(engineId);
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
