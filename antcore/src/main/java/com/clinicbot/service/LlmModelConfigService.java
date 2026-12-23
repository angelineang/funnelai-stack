package com.clinicbot.service;

import com.clinicbot.config.AnthropicProperties;
import com.clinicbot.config.DeepSeekProperties;
import com.clinicbot.config.GeminiProperties;
import com.clinicbot.config.GrokProperties;
import com.clinicbot.config.LlamaProperties;
import com.clinicbot.config.MetaModelProperties;
import com.clinicbot.config.OpenAiProperties;
import com.clinicbot.config.QwenProperties;
import com.clinicbot.domain.CompanyModelKey;
import com.clinicbot.domain.PlatformSetting;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.CompanyModelKeyRepository;
import com.clinicbot.repository.PlatformSettingRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Resolves the chat model id for each LLM provider.
 * Order: company_model_key.model → platform_setting.llm_models → env / yml default.
 */
@Service
public class LlmModelConfigService {

    private static final int MAX_MODEL_LEN = 128;

    private final PlatformSettingRepository platformSettingRepository;
    private final CompanyModelKeyRepository companyModelKeyRepository;
    private final ObjectMapper objectMapper;
    private final OpenAiProperties openAiProperties;
    private final AnthropicProperties anthropicProperties;
    private final GeminiProperties geminiProperties;
    private final DeepSeekProperties deepSeekProperties;
    private final QwenProperties qwenProperties;
    private final LlamaProperties llamaProperties;
    private final GrokProperties grokProperties;
    private MetaModelProperties metaModelProperties;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setMetaModelProperties(MetaModelProperties metaModelProperties) {
        this.metaModelProperties = metaModelProperties;
    }

    public LlmModelConfigService(PlatformSettingRepository platformSettingRepository,
                                 CompanyModelKeyRepository companyModelKeyRepository,
                                 ObjectMapper objectMapper,
                                 OpenAiProperties openAiProperties,
                                 AnthropicProperties anthropicProperties,
                                 GeminiProperties geminiProperties,
                                 DeepSeekProperties deepSeekProperties,
                                 QwenProperties qwenProperties,
                                 LlamaProperties llamaProperties,
                                 GrokProperties grokProperties) {
        this.platformSettingRepository = platformSettingRepository;
        this.companyModelKeyRepository = companyModelKeyRepository;
        this.objectMapper = objectMapper;
        this.openAiProperties = openAiProperties;
        this.anthropicProperties = anthropicProperties;
        this.geminiProperties = geminiProperties;
        this.deepSeekProperties = deepSeekProperties;
        this.qwenProperties = qwenProperties;
        this.llamaProperties = llamaProperties;
        this.grokProperties = grokProperties;
    }

    /** Effective model for this provider and company (may be blank if misconfigured). */
    @Transactional(readOnly = true)
    public String resolve(String provider, Tenant tenant) {
        String id = normalizeProvider(provider);
        if (id.isEmpty()) {
            return "";
        }
        if (tenant != null && tenant.getId() != null && companyModelKeyRepository != null) {
            CompanyModelKey row = companyModelKeyRepository
                    .findByTenantIdAndProvider(tenant.getId(), id).orElse(null);
            if (row != null && hasText(row.getModel())) {
                return row.getModel().trim();
            }
        }
        String platform = platformModel(id);
        if (hasText(platform)) {
            return platform.trim();
        }
        return envDefault(id);
    }

    /** One row per provider for the Model Route UI. */
    @Transactional(readOnly = true)
    public java.util.List<Map<String, String>> platformModelsView() {
        java.util.List<Map<String, String>> out = new java.util.ArrayList<Map<String, String>>();
        for (String provider : CompanyModelKeyService.PROVIDERS) {
            String saved = platformModel(provider);
            Map<String, String> row = new LinkedHashMap<String, String>();
            row.put("provider", provider);
            row.put("saved", hasText(saved) ? saved.trim() : "");
            row.put("envDefault", envDefault(provider));
            row.put("effective", resolve(provider, null));
            row.put("source", hasText(saved) ? "database" : "env");
            out.add(row);
        }
        return out;
    }

    /** Saved platform overrides only (empty string clears that provider back to env). */
    @Transactional(readOnly = true)
    public Map<String, String> savedPlatformModels() {
        Map<String, String> saved = readPlatformMap();
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (String provider : CompanyModelKeyService.PROVIDERS) {
            String value = saved.get(provider);
            out.put(provider, value == null ? "" : value.trim());
        }
        return out;
    }

    @Transactional
    public Map<String, String> savePlatformModels(Map<String, String> updates) {
        Map<String, String> current = new LinkedHashMap<String, String>(readPlatformMap());
        if (updates != null) {
            for (Map.Entry<String, String> entry : updates.entrySet()) {
                String provider = normalizeProvider(entry.getKey());
                if (!CompanyModelKeyService.isProvider(provider)) {
                    continue;
                }
                String model = sanitizeModel(entry.getValue());
                if (model.isEmpty()) {
                    current.remove(provider);
                } else {
                    current.put(provider, model);
                }
            }
        }
        PlatformSetting row = platformSettingRepository.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
        if (row == null) {
            row = new PlatformSetting();
            row.setId(Long.valueOf(PlatformSetting.ROW_ID));
        }
        try {
            row.setLlmModels(current.isEmpty() ? null : objectMapper.writeValueAsString(current));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not save LLM models.", ex);
        }
        platformSettingRepository.save(row);
        return savedPlatformModels();
    }

    @Transactional(readOnly = true)
    public String companyModel(Long tenantId, String provider) {
        if (tenantId == null || companyModelKeyRepository == null) {
            return "";
        }
        String id = normalizeProvider(provider);
        if (!CompanyModelKeyService.isProvider(id)) {
            return "";
        }
        CompanyModelKey row = companyModelKeyRepository.findByTenantIdAndProvider(tenantId, id).orElse(null);
        if (row == null || !hasText(row.getModel())) {
            return "";
        }
        return row.getModel().trim();
    }

    public String envDefault(String provider) {
        String id = normalizeProvider(provider);
        if ("claude".equals(id)) {
            return trim(anthropicProperties == null ? null : anthropicProperties.getModel());
        }
        if ("gemini".equals(id)) {
            return trim(geminiProperties == null ? null : geminiProperties.getModel());
        }
        if ("deepseek".equals(id)) {
            return trim(deepSeekProperties == null ? null : deepSeekProperties.getModel());
        }
        if ("qwen".equals(id)) {
            return trim(qwenProperties == null ? null : qwenProperties.getModel());
        }
        if ("llama".equals(id)) {
            return trim(llamaProperties == null ? null : llamaProperties.getModel());
        }
        if ("grok".equals(id)) {
            return trim(grokProperties == null ? null : grokProperties.getModel());
        }
        if ("muse-spark".equals(id) || "muse-ember".equals(id)) {
            return trim(metaModelProperties == null ? ("muse-ember".equals(id) ? "muse-ember-1.1" : "muse-spark-1.3")
                    : metaModelProperties.modelFor(id));
        }
        if ("openai".equals(id)) {
            return trim(openAiProperties == null ? null : openAiProperties.getChatModel());
        }
        return "";
    }

    private String platformModel(String provider) {
        Map<String, String> map = readPlatformMap();
        String value = map.get(provider);
        return value == null ? "" : value.trim();
    }

    private Map<String, String> readPlatformMap() {
        PlatformSetting row = platformSettingRepository.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
        if (row == null || row.getLlmModels() == null || row.getLlmModels().trim().isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            Map<String, String> parsed = objectMapper.readValue(
                    row.getLlmModels(), new TypeReference<Map<String, String>>() { });
            if (parsed == null || parsed.isEmpty()) {
                return Collections.emptyMap();
            }
            Map<String, String> out = new LinkedHashMap<String, String>();
            for (Map.Entry<String, String> entry : parsed.entrySet()) {
                String provider = normalizeProvider(entry.getKey());
                if (!CompanyModelKeyService.isProvider(provider)) {
                    continue;
                }
                String model = sanitizeModel(entry.getValue());
                if (!model.isEmpty()) {
                    out.put(provider, model);
                }
            }
            return out;
        } catch (Exception ex) {
            return Collections.emptyMap();
        }
    }

    static String sanitizeModel(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (trimmed.length() > MAX_MODEL_LEN) {
            throw new IllegalArgumentException("Model id is too long (max " + MAX_MODEL_LEN + ").");
        }
        if (trimmed.indexOf('\n') >= 0 || trimmed.indexOf('\r') >= 0 || trimmed.indexOf(' ') >= 0) {
            throw new IllegalArgumentException("Model id cannot contain spaces or line breaks.");
        }
        return trimmed;
    }

    private static String normalizeProvider(String provider) {
        return provider == null ? "" : provider.trim().toLowerCase();
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
