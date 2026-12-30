package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.AiReportService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AI-Generated Reports under Analytics. Viewing needs a company session;
 * Generate (spends model tokens) and Delete are owner/admin (or superuser),
 * same gate as GEO run / SEO refresh.
 */
@RestController
@RequestMapping("/api/analytics/{tenantCode}/reports")
public class AiReportController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final AiReportService aiReportService;

    public AiReportController(PortalAuthService portalAuthService,
                              PortalAccessService portalAccessService,
                              AiReportService aiReportService) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.aiReportService = aiReportService;
    }

    @GetMapping
    public Map<String, Object> list(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("reports", aiReportService.list(tenant));
        return out;
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@RequestHeader(value = "Authorization", required = false) String authorization,
                                   @PathVariable String tenantCode,
                                   @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return aiReportService.get(tenant, id);
    }

    @PostMapping("/generate")
    public Map<String, Object> generate(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode,
                                        @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireManager(authorization, tenantCode);
        Object language = body == null ? null : body.get("language");
        return aiReportService.generate(tenant, language == null ? null : String.valueOf(language));
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode,
                                      @PathVariable Long id) {
        Tenant tenant = requireManager(authorization, tenantCode);
        aiReportService.delete(tenant, id);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("deleted", Boolean.TRUE);
        out.put("reports", aiReportService.list(tenant));
        return out;
    }

    private Tenant requireManager(String auth, String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = portalAuthService.findSessionUser(auth);
        if (user == null || !(portalAccessService.isSuperuser(user)
                || portalAccessService.canManageUsers(user))) {
            throw new PortalForbiddenException("Only the company owner/admin can generate or delete AI reports.");
        }
        return tenant;
    }
}
