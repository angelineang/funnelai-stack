package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.GeoReportService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/** GEO (AI visibility) report under Analytics, beside the SEO report. */
@RestController
@RequestMapping("/api/analytics/{tenantCode}/geo")
public class GeoController {

    private final PortalAuthService portalAuthService;
    private final GeoReportService geoReportService;

    public GeoController(PortalAuthService portalAuthService, GeoReportService geoReportService) {
        this.portalAuthService = portalAuthService;
        this.geoReportService = geoReportService;
    }

    @GetMapping
    public Map<String, Object> report(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return geoReportService.report(tenant);
    }

    @PostMapping("/checks")
    public Map<String, Object> addCheck(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode,
                                        @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return geoReportService.row(geoReportService.addCheck(tenant, body));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    @PostMapping("/import")
    public Map<String, Object> importCsv(@RequestHeader(value = "Authorization", required = false) String authorization,
                                         @PathVariable String tenantCode,
                                         @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Object csv = body == null ? null : body.get("csv");
        return geoReportService.importCsv(tenant, csv == null ? null : String.valueOf(csv));
    }
}
