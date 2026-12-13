package com.clinicbot.service;

import com.clinicbot.config.AnthropicProperties;
import com.clinicbot.config.AppProperties;
import com.clinicbot.config.DeepSeekProperties;
import com.clinicbot.config.GeminiProperties;
import com.clinicbot.config.GrokProperties;
import com.clinicbot.config.LlamaProperties;
import com.clinicbot.config.OpenAiProperties;
import com.clinicbot.config.QwenProperties;
import com.clinicbot.config.RunwayProperties;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final GrokProperties grokProperties;
    private final CompanyModelKeyService companyModelKeyService;
    private final RunwayProperties runwayProperties;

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
        this(tenantRepository, tenantService, openAiClientService, openAiProperties, objectMapper, appProperties,
                anthropicProperties, geminiProperties, deepSeekProperties, llamaProperties, qwenProperties, null, null, null);
    }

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
                              QwenProperties qwenProperties,
                              CompanyModelKeyService companyModelKeyService) {
        this(tenantRepository, tenantService, openAiClientService, openAiProperties, objectMapper, appProperties,
                anthropicProperties, geminiProperties, deepSeekProperties, llamaProperties, qwenProperties, null,
                companyModelKeyService, null);
    }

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
                              QwenProperties qwenProperties,
                              GrokProperties grokProperties,
                              CompanyModelKeyService companyModelKeyService) {
        this(tenantRepository, tenantService, openAiClientService, openAiProperties, objectMapper, appProperties,
                anthropicProperties, geminiProperties, deepSeekProperties, llamaProperties, qwenProperties,
                grokProperties, companyModelKeyService, null);
    }

    @Autowired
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
                              QwenProperties qwenProperties,
                              GrokProperties grokProperties,
                              CompanyModelKeyService companyModelKeyService,
                              RunwayProperties runwayProperties) {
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
        this.grokProperties = grokProperties;
        this.companyModelKeyService = companyModelKeyService;
        this.runwayProperties = runwayProperties;
    }

    /** Engine id assigned to the Video generation role (runway, seedance, …). */
    public String videoEngine(Tenant tenant) {
        if (tenant == null) {
            return "";
        }
        return readStack(tenant).path("video").asText("").trim();
    }

    /** Engine id assigned to the Voice & audio role (eleven, seed-audio, …). */
    public String voiceEngine(Tenant tenant) {
        if (tenant == null) {
            return "";
        }
        return readStack(tenant).path("voice").asText("").trim();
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
        return stack(tenantCode, false);
    }

    /** includeCompanyKeys adds a masked company key for owners and admins. The full key is never included. */
    @Transactional
    public Map<String, Object> stack(String tenantCode, boolean includeCompanyKeys) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        ObjectNode saved = readStack(tenant);
        boolean platformOn = openAiLive();
        List<Map<String, Object>> engines = catalog(tenant, platformOn);
        if (includeCompanyKeys) {
            attachMasks(tenant, engines);
        }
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
        return assign(tenantCode, roleId, engineId, false);
    }

    @Transactional
    public Map<String, Object> assign(String tenantCode, String roleId, String engineId, boolean includeCompanyKeys) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        String[] role = role(roleId);
        if (role == null) {
            throw new IllegalArgumentException("Unknown stack role.");
        }
        boolean platformOn = openAiLive();
        Map<String, Object> engine = index(catalog(tenant, platformOn)).get(engineId);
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
        return stack(tenantCode, includeCompanyKeys);
    }

    /** Saves one company key and returns the stack with a mask. The full key is not in the map. */
    @Transactional
    public Map<String, Object> saveCompanyKey(String tenantCode, String provider, String apiKey) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        if (companyModelKeyService == null || tenant.getId() == null) {
            throw new IllegalArgumentException("Choose a company.");
        }
        companyModelKeyService.save(tenant.getId(), provider, apiKey);
        return stack(tenantCode, true);
    }

    /** Removes one company key so chat for that provider uses the platform key again. */
    @Transactional
    public Map<String, Object> clearCompanyKey(String tenantCode, String provider) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        if (companyModelKeyService == null || tenant.getId() == null) {
            throw new IllegalArgumentException("Choose a company.");
        }
        companyModelKeyService.clear(tenant.getId(), provider);
        return stack(tenantCode, true);
    }

    private List<Map<String, Object>> catalog(Tenant tenant, boolean platformOn) {
        String model = openAiProperties.getChatModel();
        boolean mockOn = appProperties.getMockAi().isEnabled();
        boolean openAiPlatform = openAiPlatformKey(platformOn);
        boolean openAiCompany = companyHas(tenant, "openai");
        boolean openAiOn = openAiPlatform || openAiCompany;
        boolean claudePlatform = !mockOn && hasText(anthropicProperties.getApiKey());
        boolean claudeCompany = companyHas(tenant, "claude");
        boolean claudeOn = claudePlatform || claudeCompany;
        boolean geminiPlatform = !mockOn && hasText(geminiProperties.getApiKey());
        boolean geminiCompany = companyHas(tenant, "gemini");
        boolean geminiOn = geminiPlatform || geminiCompany;
        boolean deepseekPlatform = !mockOn && hasText(deepSeekProperties.getApiKey());
        boolean deepseekCompany = companyHas(tenant, "deepseek");
        boolean deepseekOn = deepseekPlatform || deepseekCompany;
        boolean llamaPlatform = !mockOn && hasText(llamaProperties.getApiKey());
        boolean llamaCompany = companyHas(tenant, "llama");
        boolean llamaOn = llamaPlatform || llamaCompany;
        boolean qwenPlatform = !mockOn && hasText(qwenProperties.getApiKey());
        boolean qwenCompany = companyHas(tenant, "qwen");
        boolean qwenOn = qwenPlatform || qwenCompany;
        boolean grokPlatform = grokProperties != null && !mockOn && hasText(grokProperties.getApiKey());
        boolean grokCompany = companyHas(tenant, "grok");
        boolean grokOn = grokPlatform || grokCompany;
        boolean byok = openAiCompany || claudeCompany || geminiCompany || deepseekCompany || llamaCompany || qwenCompany || grokCompany;
        if (byok) {
            openAiOn = openAiCompany;
            claudeOn = claudeCompany;
            geminiOn = geminiCompany;
            deepseekOn = deepseekCompany;
            llamaOn = llamaCompany;
            qwenOn = qwenCompany;
            grokOn = grokCompany;
        }
        String off = byok ? "Not enabled. Save a company key to use this model." : null;
        List<Map<String, Object>> engines = new ArrayList<Map<String, Object>>();
        engines.add(engine("openai", "ChatGPT / GPT-4o", "OpenAI", "llm", openAiOn,
                openAiOn ? liveNote(openAiPlatform, openAiCompany, model) : (off != null ? off : "Key is not stored yet.")));
        engines.add(engine("claude", "Claude", "Anthropic", "llm", claudeOn, claudeOn
                ? liveNote(claudePlatform, claudeCompany, anthropicProperties.getModel())
                : (off != null ? off : disconnectNote(mockOn))));
        engines.add(engine("gemini", "Gemini", "Google", "llm", geminiOn, geminiOn
                ? liveNote(geminiPlatform, geminiCompany, geminiProperties.getModel())
                : (off != null ? off : disconnectNote(mockOn))));
        engines.add(engine("grok", "Grok", "xAI", "llm", grokOn, grokOn
                ? liveNote(grokPlatform, grokCompany, grokProperties == null ? "" : grokProperties.getModel())
                : (off != null ? off : disconnectNote(mockOn))));
        engines.add(engine("deepseek", "DeepSeek", "DeepSeek", "llm", deepseekOn, deepseekOn
                ? liveNote(deepseekPlatform, deepseekCompany, deepSeekProperties.getModel())
                : (off != null ? off : disconnectNote(mockOn))));
        engines.add(engine("qwen", "Qwen", "Alibaba", "llm", qwenOn, qwenOn
                ? liveNote(qwenPlatform, qwenCompany, qwenProperties.getModel())
                : (off != null ? off : disconnectNote(mockOn))));
        engines.add(engine("llama", "Llama", "Meta", "llm", llamaOn, llamaOn
                ? liveNote(llamaPlatform, llamaCompany, llamaProperties.getModel())
                : (off != null ? off : disconnectNote(mockOn))));
        boolean runwayOn = !mockOn && runwayProperties != null && hasText(runwayProperties.getApiKey());
        String runwayKeyHint = "Set RUNWAY_API_KEY from https://dev.runway.com (prepaid API credits).";
        for (VideoModelCatalog.EngineDef def : VideoModelCatalog.engines()) {
            if (!def.runwayHosted) {
                engines.add(engine(def.id, def.name, def.vendor, "video", false,
                        "Sora Videos API is retired; not available."));
                continue;
            }
            String note = runwayOn
                    ? ("Live via RUNWAY_API_KEY (model " + def.defaultModel + " on Runway Dev).")
                    : runwayKeyHint;
            engines.add(engine(def.id, def.name, def.vendor, "video", runwayOn, note));
        }
        for (VoiceModelCatalog.EngineDef def : VoiceModelCatalog.engines()) {
            String note = runwayOn
                    ? ("Live via RUNWAY_API_KEY (model " + def.defaultModel + " on Runway Dev).")
                    : runwayKeyHint;
            engines.add(engine(def.id, def.name, def.vendor, "voice", runwayOn, note));
        }
        return engines;
    }

    private boolean openAiLive() {
        return "OPENAI".equals(openAiClientService.provider());
    }

    /** Platform ChatGPT is connected only when its own environment key is set. */
    private boolean openAiPlatformKey(boolean platformOn) {
        if (!platformOn || openAiProperties == null) {
            return false;
        }
        return hasText(openAiProperties.getApiKey());
    }

    private boolean companyHas(Tenant tenant, String provider) {
        if (companyModelKeyService == null || tenant == null || tenant.getId() == null) {
            return false;
        }
        return companyModelKeyService.has(tenant.getId(), provider);
    }

    private void attachMasks(Tenant tenant, List<Map<String, Object>> engines) {
        for (Map<String, Object> engine : engines) {
            String id = String.valueOf(engine.get("id"));
            if (!CompanyModelKeyService.isProvider(id)) {
                continue;
            }
            String mask = "";
            if (tenant != null && tenant.getId() != null && companyModelKeyService != null) {
                mask = companyModelKeyService.masked(tenant.getId(), id);
            }
            engine.put("companyKey", mask == null ? "" : mask);
        }
    }

    private static String liveNote(boolean platform, boolean company, String model) {
        String shown = model == null ? "" : model.trim();
        if (company) {
            return "Using this company's key. Live model " + shown;
        }
        return "Live model " + shown;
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
        } else if ("grok".equals(engineId) && grokProperties != null) {
            model = grokProperties.getModel();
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
                || "qwen".equals(engineId) || "llama".equals(engineId) || "grok".equals(engineId);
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
