package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.RoutingRuleService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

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

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final RoutingRuleService routingRuleService;

    public RoutingRuleController(PortalAuthService portalAuthService,
                                 PortalAccessService portalAccessService,
                                 RoutingRuleService routingRuleService) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.routingRuleService = routingRuleService;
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
        Map<String, List<String>> updates = parseUpdates(body);
        return wrap(routingRuleService.savePreferences(updates));
    }

    @PutMapping("/reset")
    public Map<String, Object> resetRules(@RequestHeader(value = "Authorization", required = false) String authorization) {
        requireSuperuser(authorization);
        return wrap(routingRuleService.resetToDefaults());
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
        out.put("totalRules", Integer.valueOf(rules.size()));
        out.put("note", "Conditions are defined in code. Only preference order can be changed here.");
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
