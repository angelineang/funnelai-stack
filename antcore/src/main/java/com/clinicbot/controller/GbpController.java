package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.GoogleBusinessProfileService;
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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Google Business Profile for Analytics. Viewing cached data needs a
 * company session; connect/disconnect/location/refresh are owner/admin
 * (or superuser) only, same gate as Search Console / Integrations.
 * Read-only in practice: the service only calls GET endpoints.
 */
@RestController
@RequestMapping("/api/analytics/{tenantCode}/gbp")
public class GbpController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final GoogleBusinessProfileService gbp;

    public GbpController(PortalAuthService portalAuthService,
                         PortalAccessService portalAccessService,
                         GoogleBusinessProfileService gbp) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.gbp = gbp;
    }

    @GetMapping
    public Map<String, Object> view(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return gbp.view(tenant);
    }

    @GetMapping("/connect")
    public Map<String, Object> connect(@RequestHeader(value = "Authorization", required = false) String auth,
                                       @PathVariable String tenantCode) {
        Tenant tenant = requireManager(auth, tenantCode);
        Map<String, Object> out = gbp.view(tenant);
        out.put("url", gbp.buildAuthUrl(tenant));
        return out;
    }

    @PostMapping("/disconnect")
    public Map<String, Object> disconnect(@RequestHeader(value = "Authorization", required = false) String auth,
                                          @PathVariable String tenantCode) {
        Tenant tenant = requireManager(auth, tenantCode);
        gbp.disconnect(tenant);
        return gbp.view(tenant);
    }

    @GetMapping("/locations")
    public Map<String, Object> locations(@RequestHeader(value = "Authorization", required = false) String auth,
                                         @PathVariable String tenantCode) {
        Tenant tenant = requireManager(auth, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("connected", gbp.connected(tenant));
        out.put("selectedAccount", tenant.getGbpAccount());
        out.put("selectedLocation", tenant.getGbpLocation());
        try {
            out.put("locations", gbp.connected(tenant)
                    ? gbp.listLocations(tenant) : Collections.emptyList());
        } catch (Exception e) {
            // Surface approval/no-access honestly instead of a 500; the card
            // shows syncError from the view payload.
            out.put("locations", Collections.emptyList());
            out.put("error", GoogleBusinessProfileService.classify(e));
        }
        return out;
    }

    @PostMapping("/location")
    public Map<String, Object> selectLocation(@RequestHeader(value = "Authorization", required = false) String auth,
                                              @PathVariable String tenantCode,
                                              @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireManager(auth, tenantCode);
        Object location = body == null ? null : body.get("location");
        if (location == null || String.valueOf(location).trim().isEmpty()) {
            throw new IllegalArgumentException("Choose a Business Profile location.");
        }
        Object account = body.get("account");
        return gbp.selectLocation(tenant,
                account == null ? null : String.valueOf(account).trim(),
                String.valueOf(location).trim());
    }

    @PostMapping("/sync")
    public Map<String, Object> sync(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode) {
        Tenant tenant = requireManager(auth, tenantCode);
        return gbp.sync(tenant);
    }

    private Tenant requireManager(String auth, String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = portalAuthService.findSessionUser(auth);
        if (user == null || !(portalAccessService.isSuperuser(user)
                || portalAccessService.canManageUsers(user))) {
            throw new PortalForbiddenException("Only the company owner/admin can manage Google Business Profile.");
        }
        return tenant;
    }
}
