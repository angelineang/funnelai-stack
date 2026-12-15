package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.TelemetryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Portal telemetry log: config, events, inbound/outbound. Superuser only. */
@RestController
@RequestMapping("/api/telemetry")
public class TelemetryController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final TelemetryService telemetryService;

    public TelemetryController(PortalAuthService portalAuthService,
                               PortalAccessService portalAccessService,
                               TelemetryService telemetryService) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.telemetryService = telemetryService;
    }

    /** All companies (superuser). Optional `company` filters tenant_code (contains). */
    @GetMapping
    public Map<String, Object> listAll(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @RequestParam(value = "limit", required = false, defaultValue = "50") int limit,
                                       @RequestParam(value = "offset", required = false, defaultValue = "0") int offset,
                                       @RequestParam(value = "company", required = false) String company,
                                       @RequestParam(value = "category", required = false) String category,
                                       @RequestParam(value = "module", required = false) String module,
                                       @RequestParam(value = "from", required = false) String from,
                                       @RequestParam(value = "to", required = false) String to,
                                       @RequestParam(value = "username", required = false) String username) {
        requireSuperuser(authorization);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", "");
        out.put("company", company == null ? "" : company);
        out.put("categories", telemetryService.knownCategories());
        out.put("modules", telemetryService.knownModules());
        out.put("category", category == null ? "" : category);
        out.put("module", module == null ? "" : module);
        out.put("entries", telemetryService.listAll(limit, offset, company, category, module, from, to, username));
        return out;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> list(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode,
                                    @RequestParam(value = "limit", required = false, defaultValue = "100") int limit,
                                    @RequestParam(value = "category", required = false) String category,
                                    @RequestParam(value = "module", required = false) String module) {
        requireSuperuser(authorization);
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("tenantCode", tenant.getCode());
        out.put("categories", telemetryService.knownCategories());
        out.put("modules", telemetryService.knownModules());
        out.put("category", category == null ? "" : category);
        out.put("module", module == null ? "" : module);
        out.put("entries", telemetryService.listForTenant(tenant, limit, category, module));
        return out;
    }

    private PortalUser requireSuperuser(String authorization) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        if (!portalAccessService.isSuperuser(actor)) {
            throw new PortalForbiddenException("Only the platform superuser can open telemetry.");
        }
        return actor;
    }
}
