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
import java.util.Arrays;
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
        if (row != null && row.getRoutingRulePrefs() != null && !row.getRoutingRulePrefs().trim().isEmpty()) {
            try {
                TypeReference<Map<String, List<String>>> type = new TypeReference<Map<String, List<String>>>() {};
                Map<String, List<String>> saved = objectMapper.readValue(row.getRoutingRulePrefs(), type);
                holder.applyOverrides(saved);
            } catch (Exception ex) {
                log.warn("Could not parse saved routing rule preferences: {}", ex.getMessage());
            }
        }
        if (row != null && row.getRoutingIndustryPrefs() != null && !row.getRoutingIndustryPrefs().trim().isEmpty()) {
            try {
                TypeReference<Map<String, Map<String, List<String>>>> type =
                        new TypeReference<Map<String, Map<String, List<String>>>>() {};
                Map<String, Map<String, List<String>>> saved = objectMapper.readValue(row.getRoutingIndustryPrefs(), type);
                holder.applyIndustryOverrides(saved);
            } catch (Exception ex) {
                log.warn("Could not parse saved industry routing preferences: {}", ex.getMessage());
            }
        }
        if (row != null && row.getRoutingStageOrder() != null && !row.getRoutingStageOrder().trim().isEmpty()) {
            try {
                TypeReference<List<String>> type = new TypeReference<List<String>>() {};
                holder.applyStageOrder(objectMapper.readValue(row.getRoutingStageOrder(), type));
            } catch (Exception ex) {
                log.warn("Could not parse saved routing stage order: {}", ex.getMessage());
            }
        }
    }

    /** Photo, Chinese, and Industry, in the order the engine checks them. */
    public List<String> stageOrder() {
        List<String> head = new ArrayList<String>();
        List<String> full = holder.get().getStageOrder();
        for (int i = 0; i < full.size(); i++) {
            String name = full.get(i);
            if ("PHOTO".equals(name) || "CHINESE".equals(name) || "INDUSTRY".equals(name)) {
                head.add(name);
            }
        }
        return head;
    }

    /** Saves the drag order. Technical and general stay after these three. */
    @Transactional
    public List<String> saveStageOrder(List<String> order) {
        holder.applyStageOrder(order);
        persistStageOrder(holder.get().getStageOrder());
        return stageOrder();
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
        holder.applyStageOrder(null);
        persist(new LinkedHashMap<String, List<String>>());
        persistStageOrder(holder.get().getStageOrder());
        return rulesView();
    }

    private void persistStageOrder(List<String> order) {
        try {
            String json = objectMapper.writeValueAsString(order);
            PlatformSetting row = repository.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
            if (row == null) {
                row = new PlatformSetting();
                row.setId(Long.valueOf(PlatformSetting.ROW_ID));
                row.setIdleMinutes(10);
            }
            row.setRoutingStageOrder(json);
            repository.save(row);
        } catch (Exception ex) {
            log.error("Could not persist routing stage order: {}", ex.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // Industry preference methods
    // -------------------------------------------------------------------------

    /** Returns the current per-industry model preference map as the admin view. */
    public List<Map<String, Object>> industryView() {
        Map<String, Map<String, List<String>>> active = holder.get().getIndustryPreferences();
        // Build a quick lookup of global rule defaults: ruleName → preference list
        Map<String, List<String>> globalDefaults = new LinkedHashMap<String, List<String>>();
        for (RoutingRule rule : holder.get().getRules()) {
            globalDefaults.put(rule.getName(), new ArrayList<String>(rule.getPreference()));
        }
        String[][] catalog = IndustryCatalog.all();
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (String[] row : catalog) {
            String id = row[0];
            String label = row[1];
            Map<String, List<String>> pref = active.get(id);
            Map<String, Object> entry = new LinkedHashMap<String, Object>();
            entry.put("id", id);
            entry.put("label", label);
            // When no industry-specific entry: show the global rule default and mark it
            List<String> techPref = pref != null && pref.get("TECHNICAL") != null
                    ? pref.get("TECHNICAL") : globalDefaults.get("TECHNICAL");
            List<String> genPref  = pref != null && pref.get("GENERAL") != null
                    ? pref.get("GENERAL")   : globalDefaults.get("GENERAL");
            entry.put("TECHNICAL", techPref != null ? techPref : defaultOrder());
            entry.put("GENERAL",   genPref  != null ? genPref  : defaultOrder());
            entry.put("usesGlobalDefault", Boolean.valueOf(pref == null));
            out.add(entry);
        }
        return out;
    }

    /**
     * Save per-industry preference overrides.
     * updates is industryId → (ruleName → preference list).
     */
    @Transactional
    public List<Map<String, Object>> saveIndustryPreferences(Map<String, Map<String, List<String>>> updates) {
        if (updates == null || updates.isEmpty()) {
            return industryView();
        }
        Map<String, Map<String, List<String>>> current = holder.currentIndustryOverrides();
        // Start from static defaults, then merge saved overrides, then merge new updates
        Map<String, Map<String, List<String>>> merged = new LinkedHashMap<String, Map<String, List<String>>>(ModelRuleEngine.INDUSTRY_PREFERENCES);
        merged.putAll(current);
        merged.putAll(updates);
        holder.applyIndustryOverrides(merged);
        persistIndustry(merged);
        return industryView();
    }

    /** Reset industry preferences back to the code-defined defaults. */
    @Transactional
    public List<Map<String, Object>> resetIndustryToDefaults() {
        holder.applyIndustryOverrides(new LinkedHashMap<String, Map<String, List<String>>>());
        persistIndustry(new LinkedHashMap<String, Map<String, List<String>>>());
        return industryView();
    }

    private void persistIndustry(Map<String, Map<String, List<String>>> prefs) {
        try {
            String json = objectMapper.writeValueAsString(prefs);
            PlatformSetting row = repository.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
            if (row == null) {
                row = new PlatformSetting();
                row.setId(Long.valueOf(PlatformSetting.ROW_ID));
                row.setIdleMinutes(10);
            }
            row.setRoutingIndustryPrefs(json);
            repository.save(row);
        } catch (Exception ex) {
            log.error("Could not persist industry routing preferences: {}", ex.getMessage());
        }
    }

    private static List<String> defaultOrder() {
        return Arrays.asList("gemini", "openai", "claude");
    }
}
