package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.CatalogService;
import com.clinicbot.service.OnboardingService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Six-step onboarding wizard: profile, channels, knowledge, contacts, calendar, go-live. */
@RestController
@RequestMapping("/api/onboarding")
public class OnboardingController {

    private final PortalAuthService portalAuthService;
    private final OnboardingService onboardingService;
    private PortalAccessService portalAccessService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPortalAccessService(PortalAccessService portalAccessService) {
        this.portalAccessService = portalAccessService;
    }

    public OnboardingController(PortalAuthService portalAuthService, OnboardingService onboardingService) {
        this.portalAuthService = portalAuthService;
        this.onboardingService = onboardingService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> state(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return onboardingService.state(tenant);
    }

    /** Sample/demo preview: in-memory only, never saved to the tenant. */
    @GetMapping("/{tenantCode}/demo")
    public Map<String, Object> demo(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return onboardingService.demoPreview(tenant);
    }

    @PostMapping("/{tenantCode}/profile")
    public Map<String, Object> profile(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode,
                                       @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        // Business type is owner/admin controlled, in Setup as in Catalog.
        String wanted = body == null ? null
                : CatalogService.normalizeType(String.valueOf(body.get("businessType")));
        if (wanted != null && !wanted.equals(CatalogService.typeOf(tenant))
                && portalAccessService != null) {
            PortalUser actor = portalAuthService.findSessionUser(authorization);
            if (actor == null || !portalAccessService.canManageUsers(actor)) {
                throw new PortalForbiddenException(
                        "Only the company owner or admin can change the business type.");
            }
            tenant.setBusinessTypeSetBy(actor.getEmail() != null ? actor.getEmail() : actor.getUsername());
        }
        return onboardingService.saveProfile(tenant, body);
    }

    @PostMapping("/{tenantCode}/progress")
    public Map<String, Object> progress(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode,
                                        @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        int step = body != null && body.get("step") instanceof Number
                ? ((Number) body.get("step")).intValue() : 0;
        String action = body == null || body.get("action") == null ? "" : String.valueOf(body.get("action"));
        return onboardingService.progress(tenant, step, action);
    }

    @PostMapping("/{tenantCode}/contacts")
    public Map<String, Object> contacts(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode,
                                        @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String csv = body == null || body.get("csv") == null ? "" : String.valueOf(body.get("csv"));
        boolean optIn = body != null && Boolean.TRUE.equals(body.get("optIn"));
        boolean attested = body != null && Boolean.TRUE.equals(body.get("consentAttested"));
        return onboardingService.importContacts(tenant, csv, optIn, attested);
    }

    @PostMapping("/{tenantCode}/tested")
    public Map<String, Object> tested(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return onboardingService.markTested(tenant);
    }

    @PostMapping("/{tenantCode}/complete")
    public Map<String, Object> complete(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return onboardingService.complete(tenant);
    }
}
