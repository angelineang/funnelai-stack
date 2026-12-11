package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.TelemetryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Portal telemetry log: settings/config changes and inbox events. */
@RestController
@RequestMapping("/api/telemetry")
public class TelemetryController {

    private final PortalAuthService portalAuthService;
    private final TelemetryService telemetryService;

    public TelemetryController(PortalAuthService portalAuthService, TelemetryService telemetryService) {
        this.portalAuthService = portalAuthService;
        this.telemetryService = telemetryService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> list(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode,
                                    @RequestParam(value = "limit", required = false, defaultValue = "100") int limit) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.put("entries", telemetryService.listForTenant(tenant, limit));
        return out;
    }
}
