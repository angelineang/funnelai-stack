package com.clinicbot.service;

import com.clinicbot.domain.PlatformSetting;
import com.clinicbot.repository.PlatformSettingRepository;
import com.clinicbot.service.VideoModelCatalog.EngineDef;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Platform defaults for Runway Dev video model ids (engine → model).
 * Stored in platform_setting.video_models.
 */
@Service
public class VideoModelConfigService {

    private static final int MAX_MODEL_LEN = 64;

    private final PlatformSettingRepository platformSettingRepository;
    private final ObjectMapper objectMapper;

    public VideoModelConfigService(PlatformSettingRepository platformSettingRepository,
                                   ObjectMapper objectMapper) {
        this.platformSettingRepository = platformSettingRepository;
        this.objectMapper = objectMapper;
    }

    /** Effective Runway model id for this engine (blank if engine is not Runway-hosted). */
    @Transactional(readOnly = true)
    public String resolve(String engineId) {
        EngineDef def = VideoModelCatalog.get(engineId);
        if (def == null || !def.runwayHosted) {
            return "";
        }
        String saved = platformModel(def.id);
        if (hasText(saved)) {
            return saved.trim();
        }
        return def.defaultModel;
    }

    @Transactional(readOnly = true)
    public List<Map<String, String>> platformModelsView() {
        List<Map<String, String>> out = new ArrayList<Map<String, String>>();
        for (EngineDef def : VideoModelCatalog.engines()) {
            if (!def.runwayHosted) {
                continue;
            }
            String saved = platformModel(def.id);
            Map<String, String> row = new LinkedHashMap<String, String>();
            row.put("engine", def.id);
            row.put("name", def.name);
            row.put("vendor", def.vendor);
            row.put("saved", hasText(saved) ? saved.trim() : "");
            row.put("envDefault", def.defaultModel);
            row.put("effective", resolve(def.id));
            row.put("source", hasText(saved) ? "database" : "default");
            out.add(row);
        }
        return out;
    }

    @Transactional
    public void savePlatformModels(Map<String, String> updates) {
        if (updates == null || updates.isEmpty()) {
            return;
        }
        Map<String, String> current = new LinkedHashMap<String, String>(readAll());
        for (Map.Entry<String, String> entry : updates.entrySet()) {
            EngineDef def = VideoModelCatalog.get(entry.getKey());
            if (def == null || !def.runwayHosted) {
                throw new IllegalArgumentException("Unknown video engine: " + entry.getKey());
            }
            String model = sanitizeModel(entry.getValue());
            if (!hasText(model)) {
                current.remove(def.id);
            } else {
                current.put(def.id, model);
            }
        }
        PlatformSetting row = platformSettingRepository.findById(PlatformSetting.ROW_ID)
                .orElseGet(() -> {
                    PlatformSetting created = new PlatformSetting();
                    created.setId(PlatformSetting.ROW_ID);
                    return created;
                });
        try {
            row.setVideoModels(current.isEmpty() ? null : objectMapper.writeValueAsString(current));
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not save video models.");
        }
        platformSettingRepository.save(row);
    }

    private String platformModel(String engineId) {
        return readAll().getOrDefault(engineId, "");
    }

    private Map<String, String> readAll() {
        PlatformSetting row = platformSettingRepository.findById(PlatformSetting.ROW_ID).orElse(null);
        if (row == null || row.getVideoModels() == null || row.getVideoModels().trim().isEmpty()) {
            return new LinkedHashMap<String, String>();
        }
        try {
            Map<String, String> parsed = objectMapper.readValue(
                    row.getVideoModels(), new TypeReference<Map<String, String>>() { });
            if (parsed == null || parsed.isEmpty()) {
                return new LinkedHashMap<String, String>();
            }
            Map<String, String> out = new LinkedHashMap<String, String>();
            for (Map.Entry<String, String> e : parsed.entrySet()) {
                EngineDef def = VideoModelCatalog.get(e.getKey());
                if (def == null || !def.runwayHosted) {
                    continue;
                }
                String model = sanitizeModel(e.getValue());
                if (hasText(model)) {
                    out.put(def.id, model);
                }
            }
            return out;
        } catch (Exception e) {
            return new LinkedHashMap<String, String>();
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
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.') {
                continue;
            }
            throw new IllegalArgumentException("Model id has invalid characters.");
        }
        return trimmed;
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
