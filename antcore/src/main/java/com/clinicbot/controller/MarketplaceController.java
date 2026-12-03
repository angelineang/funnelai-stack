package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.MarketplaceService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/marketplace")
public class MarketplaceController {

    private final PortalAuthService portalAuthService;
    private final MarketplaceService marketplaceService;

    public MarketplaceController(PortalAuthService portalAuthService, MarketplaceService marketplaceService) {
        this.portalAuthService = portalAuthService;
        this.marketplaceService = marketplaceService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> list(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return marketplaceService.view(tenant);
    }

    @PostMapping("/hire")
    public ResponseEntity<?> hire(@RequestHeader(value = "Authorization", required = false) String authorization,
                                  @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, body == null ? null : body.get("tenantCode"));
        try {
            return ResponseEntity.ok(marketplaceService.hire(tenant, body.get("listingCode")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(409).body(error(ex.getMessage()));
        }
    }

    private static Map<String, Object> error(String message) {
        Map<String, Object> err = new HashMap<String, Object>();
        err.put("message", message);
        return err;
    }
}
