package com.clinicbot.controller;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.service.CustomerIdentityService;
import com.clinicbot.service.LeadDeletionService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Cross-channel customer merge: suggestions, manual merge/unmerge, search.
 *  Same tenant gate as the inbox (staff who can see conversations). */
@RestController
@RequestMapping("/api/customers")
public class CustomerIdentityController {

    private final CustomerIdentityService service;
    private final LeadDeletionService leadDeletionService;
    private final LeadRepository leadRepository;
    private final PortalAuthService portalAuthService;

    public CustomerIdentityController(CustomerIdentityService service,
                                      LeadDeletionService leadDeletionService,
                                      LeadRepository leadRepository,
                                      PortalAuthService portalAuthService) {
        this.service = service;
        this.leadDeletionService = leadDeletionService;
        this.leadRepository = leadRepository;
        this.portalAuthService = portalAuthService;
    }

    @GetMapping("/{tenantCode}/for-lead")
    public Map<String, Object> forLead(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode,
                                       @RequestParam(required = false) Long leadId,
                                       @RequestParam(required = false) String waUser) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Lead lead = resolve(tenant, leadId, waUser);
        // First open after deploy: backfill identities + strong auto-merge.
        service.backfill(tenant);
        lead = leadRepository.findById(lead.getId()).orElse(lead);
        return service.view(tenant, lead);
    }

    @GetMapping("/{tenantCode}/merge-preview")
    public Map<String, Object> mergePreview(@RequestHeader(value = "Authorization", required = false) String authorization,
                                            @PathVariable String tenantCode,
                                            @RequestParam Long leadId,
                                            @RequestParam(required = false) String otherLeadIds) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        List<Long> others = new ArrayList<Long>();
        if (otherLeadIds != null) {
            for (String part : otherLeadIds.split(",")) {
                Long n = num(part);
                if (n != null && !others.contains(n)) others.add(n);
            }
        }
        return service.mergePreview(tenant, leadId, others);
    }

    @PostMapping("/{tenantCode}/merge")
    public Map<String, Object> merge(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode,
                                     @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        List<Long> others = nums(body.get("otherLeadIds"));
        if (!others.isEmpty()) return service.mergeMany(tenant, num(body.get("leadId")), others);
        return service.mergeByLeadIds(tenant, num(body.get("leadId")), num(body.get("otherLeadId")), "manual");
    }

    @PostMapping("/{tenantCode}/dismiss")
    public Map<String, Object> dismiss(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode,
                                       @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        List<Long> others = nums(body.get("otherLeadIds"));
        if (!others.isEmpty()) service.dismissMany(tenant, num(body.get("leadId")), others);
        else service.dismiss(tenant, num(body.get("leadId")), num(body.get("otherLeadId")));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        return out;
    }

    @PostMapping("/{tenantCode}/unmerge")
    public Map<String, Object> unmerge(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode,
                                       @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return service.unmerge(tenant,
                body == null ? null : num(body.get("auditId")),
                body == null ? null : num(body.get("leadId")));
    }

    @GetMapping("/{tenantCode}/search")
    public Map<String, Object> search(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode,
                                      @RequestParam(required = false) String q,
                                      @RequestParam(required = false) Long excludeLeadId) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        List<Map<String, Object>> rows = service.search(tenant, q, excludeLeadId);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("customers", rows);
        return out;
    }

    /** Permanent contact deletion. Owner/admin of this company only. */
    @DeleteMapping("/{tenantCode}/lead/{leadId}")
    public Map<String, Object> deleteLead(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode,
                                          @PathVariable Long leadId) {
        Tenant tenant = portalAuthService.requireCompanyAdmin(authorization, tenantCode);
        return leadDeletionService.deleteLead(tenant, leadId,
                portalAuthService.actorLabel(authorization));
    }

    @PostMapping("/{tenantCode}/backfill")
    public Map<String, Object> backfill(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return service.backfill(tenant);
    }

    private Lead resolve(Tenant tenant, Long leadId, String waUser) {
        if (leadId != null) return service.requireLead(tenant, leadId);
        if (waUser != null && !waUser.trim().isEmpty()) {
            Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser.trim()).orElse(null);
            if (lead != null) return lead;
        }
        throw new IllegalArgumentException("Customer not found in this company.");
    }

    private static List<Long> nums(Object value) {
        List<Long> out = new ArrayList<Long>();
        if (value instanceof List) {
            for (Object item : (List<?>) value) {
                Long n = num(item);
                if (n != null && !out.contains(n)) out.add(n);
            }
        }
        return out;
    }

    private static Long num(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return Long.valueOf(((Number) value).longValue());
        try { return Long.valueOf(String.valueOf(value).trim()); }
        catch (NumberFormatException e) { return null; }
    }
}
