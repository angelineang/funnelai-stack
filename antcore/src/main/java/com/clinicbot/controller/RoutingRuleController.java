package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.RouteScoreBook;
import com.clinicbot.service.RouteScoreService;
import com.clinicbot.service.RoutingRuleService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/**
 * Superuser-only endpoints for the model routing rule engine.
 *
 * GET  /api/admin/routing-rules
 *   Returns all rules with name, description, preference list, and priority.
 *
 * PUT  /api/admin/routing-rules
 *   Body: { "rules": [{ "name": "IMAGE", "preference": ["gemini","openai",...] }, ...] }
 *   Updates preference order for the named rules. Conditions stay in code.
 *   Returns the updated rule list.
 *
 * PUT  /api/admin/routing-rules/reset
 *   Resets all preferences back to the code-defined defaults.
 */
@RestController
@RequestMapping("/api/admin/routing-rules")
public class RoutingRuleController {

    private static final List<String> LEARNING_STAGES = Arrays.asList("PHOTO", "CHINESE", "TECHNICAL", "GENERAL");

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final RoutingRuleService routingRuleService;
    private final RouteScoreService routeScoreService;

    public RoutingRuleController(PortalAuthService portalAuthService,
                                 PortalAccessService portalAccessService,
                                 RoutingRuleService routingRuleService,
                                 RouteScoreService routeScoreService) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.routingRuleService = routingRuleService;
        this.routeScoreService = routeScoreService;
    }

    @GetMapping
    public Map<String, Object> getRules(@RequestHeader(value = "Authorization", required = false) String authorization) {
        requireSuperuser(authorization);
        return wrap(routingRuleService.rulesView());
    }

    @PutMapping
    public Map<String, Object> saveRules(@RequestHeader(value = "Authorization", required = false) String authorization,
                                         @RequestBody Map<String, Object> body) {
        requireSuperuser(authorization);
        List<String> order = parseOrder(body);
        if (!order.isEmpty()) {
            routingRuleService.saveStageOrder(order);
        }
        Map<String, List<String>> updates = parseUpdates(body);
        if (!updates.isEmpty()) {
            return wrap(routingRuleService.savePreferences(updates));
        }
        return wrap(routingRuleService.rulesView());
    }

    @PutMapping("/reset")
    public Map<String, Object> resetRules(@RequestHeader(value = "Authorization", required = false) String authorization) {
        requireSuperuser(authorization);
        return wrap(routingRuleService.resetToDefaults());
    }

    // Industry preference endpoints ----------------------------------------

    @GetMapping("/industry")
    public Map<String, Object> getIndustryRules(@RequestHeader(value = "Authorization", required = false) String authorization) {
        requireSuperuser(authorization);
        return wrapIndustry(routingRuleService.industryView());
    }

    @PutMapping("/industry")
    public Map<String, Object> saveIndustryRules(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                  @RequestBody Map<String, Object> body) {
        requireSuperuser(authorization);
        Map<String, Map<String, List<String>>> updates = parseIndustryUpdates(body);
        return wrapIndustry(routingRuleService.saveIndustryPreferences(updates));
    }

    @PutMapping("/industry/reset")
    public Map<String, Object> resetIndustryRules(@RequestHeader(value = "Authorization", required = false) String authorization) {
        requireSuperuser(authorization);
        return wrapIndustry(routingRuleService.resetIndustryToDefaults());
    }

    // -------------------------------------------------------------------------

    private void requireSuperuser(String authorization) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        if (!portalAccessService.isSuperuser(actor)) {
            throw new PortalForbiddenException("Only the platform superuser can access this.");
        }
    }

    private Map<String, Object> wrap(List<Map<String, Object>> rules) {
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<String, Object>();
        out.put("rules", rules);
        out.put("order", routingRuleService.stageOrder());
        out.put("totalRules", Integer.valueOf(rules.size()));
        out.put("note", "Drag Photo, Chinese, and Industry. Technical and general stay last.");
        return out;
    }

    private Map<String, Object> wrapIndustry(List<Map<String, Object>> industries) {
        Map<String, List<String>> shared = sharedPreferences();
        List<Map<String, Object>> enriched = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : industries) {
            enriched.add(enrichIndustry(row, shared));
        }
        Map<String, Object> none = new LinkedHashMap<String, Object>();
        none.put("id", RouteScoreBook.NO_INDUSTRY);
        none.put("label", "Default (no industry)");
        none.put("TECHNICAL", shared.get("TECHNICAL"));
        none.put("GENERAL", shared.get("GENERAL"));
        none.put("usesGlobalDefault", Boolean.TRUE);
        enriched.add(0, enrichIndustry(none, shared));

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("industries", enriched);
        return out;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> enrichIndustry(Map<String, Object> row, Map<String, List<String>> shared) {
        Map<String, Object> out = new LinkedHashMap<String, Object>(row);
        String industryId = row.get("id") instanceof String ? (String) row.get("id") : RouteScoreBook.NO_INDUSTRY;
        Map<String, Object> stages = new LinkedHashMap<String, Object>();
        boolean anyLearning = false;
        Instant latest = null;
        for (String stage : LEARNING_STAGES) {
            List<String> written;
            if ("PHOTO".equals(stage) || "CHINESE".equals(stage)) {
                written = shared.get(stage);
            } else if (row.get(stage) instanceof List) {
                written = (List<String>) row.get(stage);
            } else {
                written = shared.get(stage);
            }
            if (written == null) {
                written = Collections.emptyList();
            }
            Map<String, Object> view = routeScoreService.stageView(industryId, stage, written);
            stages.put(stage, view);
            if (Boolean.TRUE.equals(view.get("learningActive"))) {
                anyLearning = true;
            }
            Instant at = parseInstant(view.get("lastRearranged"));
            if (at != null && (latest == null || at.isAfter(latest))) {
                latest = at;
            }
        }
        out.put("stages", stages);
        out.put("learningActive", Boolean.valueOf(anyLearning));
        out.put("botUses", anyLearning ? "learned" : "default");
        out.put("lastRearranged", latest == null ? null : latest.toString());
        return out;
    }

    private Map<String, List<String>> sharedPreferences() {
        Map<String, List<String>> out = new LinkedHashMap<String, List<String>>();
        for (Map<String, Object> rule : routingRuleService.rulesView()) {
            String name = rule.get("name") instanceof String ? (String) rule.get("name") : null;
            if (name == null || !(rule.get("preference") instanceof List)) {
                continue;
            }
            List<String> pref = new ArrayList<String>();
            for (Object item : (List<?>) rule.get("preference")) {
                if (item instanceof String) {
                    pref.add((String) item);
                }
            }
            out.put(name, pref);
        }
        return out;
    }

    private static Instant parseInstant(Object value) {
        if (!(value instanceof String) || ((String) value).isEmpty()) {
            return null;
        }
        try {
            return Instant.parse((String) value);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Map<String, List<String>>> parseIndustryUpdates(Map<String, Object> body) {
        Map<String, Map<String, List<String>>> out = new LinkedHashMap<String, Map<String, List<String>>>();
        if (body == null) return out;
        for (Map.Entry<String, Object> entry : body.entrySet()) {
            String industryId = entry.getKey();
            if (!(entry.getValue() instanceof Map)) continue;
            Map<String, Object> ruleMap = (Map<String, Object>) entry.getValue();
            Map<String, List<String>> rulePref = new LinkedHashMap<String, List<String>>();
            for (Map.Entry<String, Object> rEntry : ruleMap.entrySet()) {
                String ruleName = rEntry.getKey().toUpperCase();
                if (!(rEntry.getValue() instanceof List)) continue;
                List<String> pref = new java.util.ArrayList<String>();
                for (Object p : (List<?>) rEntry.getValue()) {
                    if (p instanceof String) pref.add((String) p);
                }
                if (!pref.isEmpty()) rulePref.put(ruleName, pref);
            }
            if (!rulePref.isEmpty()) out.put(industryId, rulePref);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private List<String> parseOrder(Map<String, Object> body) {
        List<String> out = new java.util.ArrayList<String>();
        if (body == null || !(body.get("order") instanceof List)) {
            return out;
        }
        for (Object item : (List<?>) body.get("order")) {
            if (item instanceof String && ((String) item).trim().length() > 0) {
                out.add(((String) item).trim());
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private Map<String, List<String>> parseUpdates(Map<String, Object> body) {
        java.util.Map<String, List<String>> out = new java.util.LinkedHashMap<String, List<String>>();
        if (body == null) {
            return out;
        }
        Object rulesObj = body.get("rules");
        if (!(rulesObj instanceof List)) {
            return out;
        }
        for (Object item : (List<?>) rulesObj) {
            if (!(item instanceof Map)) continue;
            Map<String, Object> rule = (Map<String, Object>) item;
            String name = rule.get("name") instanceof String ? (String) rule.get("name") : null;
            Object prefObj = rule.get("preference");
            if (name == null || !(prefObj instanceof List)) continue;
            List<String> pref = new java.util.ArrayList<String>();
            for (Object p : (List<?>) prefObj) {
                if (p instanceof String) pref.add((String) p);
            }
            if (name.trim().length() > 0 && !pref.isEmpty()) {
                out.put(name.trim().toUpperCase(), pref);
            }
        }
        return out;
    }
}
