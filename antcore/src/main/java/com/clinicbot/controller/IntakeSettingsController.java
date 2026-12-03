package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.IntakeSettingsService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/settings/intake")
public class IntakeSettingsController {

    private final PortalAuthService portalAuthService;
    private final IntakeSettingsService intakeSettingsService;

    public IntakeSettingsController(PortalAuthService portalAuthService, IntakeSettingsService intakeSettingsService) {
        this.portalAuthService = portalAuthService;
        this.intakeSettingsService = intakeSettingsService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> get(@RequestHeader(value = "Authorization", required = false) String authorization,
                                   @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("questions", intakeSettingsService.questionMaps(tenant));
        out.put("handoverRules", intakeSettingsService.ruleMaps(tenant));
        return out;
    }

    @PutMapping("/{tenantCode}")
    @SuppressWarnings("unchecked")
    public Map<String, Object> save(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode, @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        List<Map<String, Object>> questions = (List<Map<String, Object>>) body.get("questions");
        List<Map<String, Object>> rules = (List<Map<String, Object>>) body.get("handoverRules");
        intakeSettingsService.save(
                tenant,
                intakeSettingsService.questionsFrom(questions),
                intakeSettingsService.rulesFrom(rules));
        return get(authorization, tenantCode);
    }
}
