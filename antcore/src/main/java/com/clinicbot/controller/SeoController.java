package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.GoogleSearchConsoleService;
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

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Google Search Console SEO for Analytics. Viewing cached data needs a
 * company session; connect/disconnect/property/refresh are owner/admin
 * (or superuser) only, same gate as Integrations.
 */
@RestController
@RequestMapping("/api/analytics/{tenantCode}/seo")
public class SeoController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final GoogleSearchConsoleService gsc;

    public SeoController(PortalAuthService portalAuthService,
                         PortalAccessService portalAccessService,
                         GoogleSearchConsoleService gsc) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.gsc = gsc;
    }

    @GetMapping
    public Map<String, Object> view(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return gsc.view(tenant);
    }

    @GetMapping("/connect")
    public Map<String, Object> connect(@RequestHeader(value = "Authorization", required = false) String auth,
                                       @PathVariable String tenantCode) {
        Tenant tenant = requireManager(auth, tenantCode);
        Map<String, Object> out = gsc.view(tenant);
        out.put("url", gsc.buildAuthUrl(tenant));
        return out;
    }

    @PostMapping("/disconnect")
    public Map<String, Object> disconnect(@RequestHeader(value = "Authorization", required = false) String auth,
                                          @PathVariable String tenantCode) {
        Tenant tenant = requireManager(auth, tenantCode);
        gsc.disconnect(tenant);
        return gsc.view(tenant);
    }

    @GetMapping("/properties")
    public Map<String, Object> properties(@RequestHeader(value = "Authorization", required = false) String auth,
                                          @PathVariable String tenantCode) {
        Tenant tenant = requireManager(auth, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("connected", gsc.connected(tenant));
        out.put("selected", tenant.getGscProperty());
        out.put("properties", gsc.connected(tenant)
                ? gsc.listProperties(tenant) : java.util.Collections.emptyList());
        return out;
    }

    @PostMapping("/property")
    public Map<String, Object> selectProperty(@RequestHeader(value = "Authorization", required = false) String auth,
                                              @PathVariable String tenantCode,
                                              @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireManager(auth, tenantCode);
        Object property = body == null ? null : body.get("property");
        if (property == null || String.valueOf(property).trim().isEmpty()) {
            throw new IllegalArgumentException("Choose a Search Console property.");
        }
        return gsc.selectProperty(tenant, String.valueOf(property).trim());
    }

    @PostMapping("/sync")
    public Map<String, Object> sync(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode) {
        Tenant tenant = requireManager(auth, tenantCode);
        return gsc.sync(tenant);
    }

    private Tenant requireManager(String auth, String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = portalAuthService.findSessionUser(auth);
        if (user == null || !(portalAccessService.isSuperuser(user)
                || portalAccessService.canManageUsers(user))) {
            throw new PortalForbiddenException("Only the company owner/admin can manage Search Console.");
        }
        return tenant;
    }
}
