package com.clinicbot.service;

import com.clinicbot.domain.PlatformSetting;
import com.clinicbot.repository.PlatformSettingRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads and saves model routing rule preference overrides.
 * Overrides are stored as a JSON blob on the PlatformSetting row under the
 * key ROUTING_PREFS_COLUMN so the superuser can tune model preferences at
 * runtime without a redeploy.
 *
 * Rules and their conditions are defined in ModelRuleEngine.DEFAULT_RULES.
 * Only the per-rule preference order is persisted here.
 */
@Service
public class RoutingRuleService implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(RoutingRuleService.class);

    private final PlatformSettingRepository repository;
    private final ModelRuleEngineHolder holder;
    private final ObjectMapper objectMapper;

    public RoutingRuleService(PlatformSettingRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.holder = new ModelRuleEngineHolder();
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(String... args) {
        loadSavedPreferences();
    }

    @Transactional(readOnly = true)
    public void loadSavedPreferences() {
        PlatformSetting row = repository.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
        if (row == null || row.getRoutingRulePrefs() == null || row.getRoutingRulePrefs().trim().isEmpty()) {
            return;
        }
        try {
            TypeReference<Map<String, List<String>>> type = new TypeReference<Map<String, List<String>>>() {};
            Map<String, List<String>> saved = objectMapper.readValue(row.getRoutingRulePrefs(), type);
            holder.applyOverrides(saved);
        } catch (Exception ex) {
            log.warn("Could not parse saved routing rule preferences: {}", ex.getMessage());
        }
    }

    /** Returns the current rule list as the admin view (name, description, preference, priority). */
    public List<Map<String, Object>> rulesView() {
        return holder.rulesView();
    }

    public ModelRuleEngine engine() {
        return holder.get();
    }

    /**
     * Save a new preference order for one or more rules.
     * updates is ruleName → ordered list of model ids.
     * Unknown rule names are ignored. Unknown model ids in a preference list are kept
     * but will never be chosen unless the company saves a key for that provider.
     */
    @Transactional
    public List<Map<String, Object>> savePreferences(Map<String, List<String>> updates) {
        if (updates == null || updates.isEmpty()) {
            return rulesView();
        }
        Map<String, List<String>> current = holder.currentPreferences();
        for (Map.Entry<String, List<String>> entry : updates.entrySet()) {
            String ruleName = entry.getKey();
            List<String> pref = entry.getValue();
            if (pref != null && !pref.isEmpty() && current.containsKey(ruleName)) {
                current.put(ruleName, new ArrayList<String>(pref));
            }
        }
        holder.applyOverrides(current);
        persist(current);
        return rulesView();
    }

    private void persist(Map<String, List<String>> prefs) {
        try {
            String json = objectMapper.writeValueAsString(prefs);
            PlatformSetting row = repository.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
            if (row == null) {
                row = new PlatformSetting();
                row.setId(Long.valueOf(PlatformSetting.ROW_ID));
                row.setIdleMinutes(10);
            }
            row.setRoutingRulePrefs(json);
            repository.save(row);
        } catch (Exception ex) {
            log.error("Could not persist routing rule preferences: {}", ex.getMessage());
        }
    }

    /** Reset all preferences back to the code-defined defaults. */
    @Transactional
    public List<Map<String, Object>> resetToDefaults() {
        holder.applyOverrides(new LinkedHashMap<String, List<String>>());
        persist(new LinkedHashMap<String, List<String>>());
        return rulesView();
    }
}
