package com.clinicbot.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Keeps the live ModelRuleEngine instance so the superuser can tune
 * rule preferences at runtime without a redeploy.
 *
 * The conditions (IMAGE / TECHNICAL / GENERAL logic) are fixed in code
 * for security and predictability. Only the per-rule model preference
 * order is editable.
 *
 * Persistence: preference overrides are stored as a JSON blob in
 * PlatformSetting (key "routing_rule_prefs"). An empty override means
 * use the code-defined DEFAULT_RULES preference order.
 */
public class ModelRuleEngineHolder {

    private final AtomicReference<ModelRuleEngine> engine;
    private final AtomicReference<Map<String, Map<String, List<String>>>> industryOverrides;
    private final AtomicReference<List<String>> stageOrder;

    public ModelRuleEngineHolder() {
        this.engine = new AtomicReference<ModelRuleEngine>(ModelRuleEngine.DEFAULT);
        this.industryOverrides = new AtomicReference<Map<String, Map<String, List<String>>>>(new LinkedHashMap<String, Map<String, List<String>>>());
        this.stageOrder = new AtomicReference<List<String>>(ModelRuleEngine.normalizeStageOrder(null));
    }

    public ModelRuleEngine get() {
        return engine.get();
    }

    /**
     * Rebuild the engine from the saved preference overrides.
     * overrides is a map of ruleName → ordered preference list.
     * Rules not in the map keep their default preference list.
     */
    public ModelRuleEngine applyOverrides(Map<String, List<String>> overrides) {
        List<RoutingRule> base = ModelRuleEngine.DEFAULT_RULES;
        List<RoutingRule> rebuilt = new ArrayList<RoutingRule>();
        for (RoutingRule rule : base) {
            List<String> custom = overrides == null ? null : overrides.get(rule.getName());
            if (custom != null && !custom.isEmpty()) {
                rebuilt.add(new RoutingRule(
                        rule.getName(),
                        rule.getDescription(),
                        rule.getCondition(),
                        custom.toArray(new String[0])));
            } else {
                rebuilt.add(rule);
            }
        }
        ModelRuleEngine next = new ModelRuleEngine(rebuilt, industryOverrides.get(), stageOrder.get());
        engine.set(next);
        return next;
    }

    /** Rebuild with a new Photo / Chinese / Industry order. Technical and general stay last. */
    public ModelRuleEngine applyStageOrder(List<String> order) {
        List<String> normalized = ModelRuleEngine.normalizeStageOrder(order);
        stageOrder.set(normalized);
        ModelRuleEngine next = new ModelRuleEngine(engine.get().getRules(), industryOverrides.get(), normalized);
        engine.set(next);
        return next;
    }

    /** Replace the per-industry preference overrides and rebuild the engine. */
    public ModelRuleEngine applyIndustryOverrides(Map<String, Map<String, List<String>>> overrides) {
        Map<String, Map<String, List<String>>> copy = overrides == null
                ? new LinkedHashMap<String, Map<String, List<String>>>()
                : new LinkedHashMap<String, Map<String, List<String>>>(overrides);
        industryOverrides.set(copy);
        ModelRuleEngine next = new ModelRuleEngine(engine.get().getRules(), copy, stageOrder.get());
        engine.set(next);
        return next;
    }

    /**
     * Serialize the current engine's preferences as a plain map
     * (ruleName → list of model ids).
     */
    public Map<String, List<String>> currentPreferences() {
        Map<String, List<String>> out = new LinkedHashMap<String, List<String>>();
        for (RoutingRule rule : engine.get().getRules()) {
            out.put(rule.getName(), new ArrayList<String>(rule.getPreference()));
        }
        return out;
    }

    public Map<String, Map<String, List<String>>> currentIndustryOverrides() {
        return new LinkedHashMap<String, Map<String, List<String>>>(industryOverrides.get());
    }

    /** All rules as plain maps for the admin API (name, description, preference). */
    public List<Map<String, Object>> rulesView() {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        int priority = 1;
        for (RoutingRule rule : engine.get().getRules()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("name", rule.getName());
            row.put("description", rule.getDescription());
            row.put("preference", new ArrayList<String>(rule.getPreference()));
            row.put("priority", Integer.valueOf(priority++));
            out.add(row);
        }
        return out;
    }
}
