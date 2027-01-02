package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.GeoAutoCheckService;
import com.clinicbot.service.GeoReportService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * GEO (AI visibility) report under Analytics, beside the SEO report.
 * Viewing + manual recording need a company session; tracked queries,
 * Run now and weekly auto opt-in are owner/admin (or superuser) only,
 * same gate as SEO/GBP — auto runs spend API credits.
 */
@RestController
@RequestMapping("/api/analytics/{tenantCode}/geo")
public class GeoController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final GeoReportService geoReportService;
    private final GeoAutoCheckService geoAutoCheckService;

    public GeoController(PortalAuthService portalAuthService,
                         PortalAccessService portalAccessService,
                         GeoReportService geoReportService,
                         GeoAutoCheckService geoAutoCheckService) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.geoReportService = geoReportService;
        this.geoAutoCheckService = geoAutoCheckService;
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
        // IllegalArgumentException -> ApiExceptionHandler {message}; wrapping in
        // ResponseStatusException hides the reason behind generic "Bad Request".
        return geoReportService.row(geoReportService.addCheck(tenant, body));
    }

    @PostMapping("/import")
    public Map<String, Object> importCsv(@RequestHeader(value = "Authorization", required = false) String authorization,
                                         @PathVariable String tenantCode,
                                         @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Object csv = body == null ? null : body.get("csv");
        return geoReportService.importCsv(tenant, csv == null ? null : String.valueOf(csv));
    }

    /** Save tracked queries (list, or newline text). Max 10, deduped. */
    @PostMapping("/queries")
    public Map<String, Object> saveQueries(@RequestHeader(value = "Authorization", required = false) String authorization,
                                           @PathVariable String tenantCode,
                                           @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireManager(authorization, tenantCode);
        List<String> queries = new ArrayList<String>();
        Object raw = body == null ? null : body.get("queries");
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                if (item != null) queries.add(String.valueOf(item));
            }
        } else if (raw != null) {
            queries.add(String.valueOf(raw));
        }
        geoAutoCheckService.saveQueries(tenant, queries);
        return geoReportService.report(tenant);
    }

    /**
     * Start auto checks in the background and return at once — a full run is
     * ~20 AI calls and outlives the gateway timeout if done in-request.
     * Poll GET /run/status until completed/failed, then reload the report.
     */
    @PostMapping("/run")
    public Map<String, Object> run(@RequestHeader(value = "Authorization", required = false) String authorization,
                                   @PathVariable String tenantCode,
                                   @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireManager(authorization, tenantCode);
        Object force = body == null ? null : body.get("force");
        Map<String, Object> state = geoAutoCheckService.startRunNow(tenant,
                Boolean.TRUE.equals(force) || "true".equalsIgnoreCase(String.valueOf(force)));
        Map<String, Object> out = geoReportService.report(tenant);
        out.put("run", state);
        return out;
    }

    /** Poll background run progress (plain status, no internal detail). */
    @GetMapping("/run/status")
    public Map<String, Object> runStatus(@RequestHeader(value = "Authorization", required = false) String authorization,
                                         @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return geoAutoCheckService.runStatus(tenant);
    }

    /** Weekly auto-check opt-in toggle. */
    @PostMapping("/auto")
    public Map<String, Object> auto(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode,
                                    @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireManager(authorization, tenantCode);
        Object enabled = body == null ? null : body.get("enabled");
        geoAutoCheckService.setAutoEnabled(tenant, Boolean.TRUE.equals(enabled)
                || "true".equalsIgnoreCase(String.valueOf(enabled)));
        return geoReportService.report(tenant);
    }

    private Tenant requireManager(String auth, String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = portalAuthService.findSessionUser(auth);
        if (user == null || !(portalAccessService.isSuperuser(user)
                || portalAccessService.canManageUsers(user))) {
            throw new PortalForbiddenException("Only the company owner/admin can manage GEO auto checks.");
        }
        return tenant;
    }
}
