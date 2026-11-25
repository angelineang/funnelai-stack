package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.MarketplaceService;
import com.clinicbot.service.TenantService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/marketplace")
public class MarketplaceController {

    private final TenantService tenantService;
    private final MarketplaceService marketplaceService;

    public MarketplaceController(TenantService tenantService, MarketplaceService marketplaceService) {
        this.tenantService = tenantService;
        this.marketplaceService = marketplaceService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> list(@PathVariable String tenantCode) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        return marketplaceService.view(tenant);
    }

    @PostMapping("/hire")
    public ResponseEntity<?> hire(@RequestBody Map<String, String> body) {
        try {
            Tenant tenant = tenantService.requireByCode(body.get("tenantCode"));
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
