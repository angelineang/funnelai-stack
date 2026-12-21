package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.TokenUsageService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Tenant token-usage dashboard data. Portal auth for the named tenant. */
@RestController
@RequestMapping("/api/token-usage")
public class TokenUsageController {

    private final PortalAuthService portalAuthService;
    private final TokenUsageService tokenUsageService;

    public TokenUsageController(PortalAuthService portalAuthService, TokenUsageService tokenUsageService) {
        this.portalAuthService = portalAuthService;
        this.tokenUsageService = tokenUsageService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> usage(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestParam(value = "days", required = false, defaultValue = "30") int days) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.putAll(tokenUsageService.usage(tenant, days));
        return out;
    }
}
