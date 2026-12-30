package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.SocialInsightsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Facebook/Instagram insights for Analytics. Viewing cached data needs a
 * company session; Refresh (background sync, polled via GET) is owner/admin (or superuser) only.
 */
@RestController
@RequestMapping("/api/analytics/{tenantCode}/social-insights")
public class SocialInsightsController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final SocialInsightsService socialInsights;

    public SocialInsightsController(PortalAuthService portalAuthService,
                                    PortalAccessService portalAccessService,
                                    SocialInsightsService socialInsights) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.socialInsights = socialInsights;
    }

    @GetMapping
    public Map<String, Object> view(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return socialInsights.view(tenant);
    }

    @PostMapping("/sync")
    public Map<String, Object> sync(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = portalAuthService.findSessionUser(auth);
        if (user == null || !(portalAccessService.isSuperuser(user)
                || portalAccessService.canManageUsers(user))) {
            throw new PortalForbiddenException("Only the company owner/admin can refresh social insights.");
        }
        return socialInsights.syncAsync(tenant);
    }
}
