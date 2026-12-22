package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.FunnelBuilderService;
import com.clinicbot.service.FunnelTrackingService;
import com.clinicbot.service.LeadConversionService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/funnel")
public class FunnelController {

    private final PortalAuthService portalAuthService;
    private final FunnelTrackingService funnelTrackingService;
    private final LeadConversionService leadConversionService;
    private final FunnelBuilderService funnelBuilderService;

    public FunnelController(PortalAuthService portalAuthService,
                            FunnelTrackingService funnelTrackingService,
                            LeadConversionService leadConversionService,
                            FunnelBuilderService funnelBuilderService) {
        this.portalAuthService = portalAuthService;
        this.funnelTrackingService = funnelTrackingService;
        this.leadConversionService = leadConversionService;
        this.funnelBuilderService = funnelBuilderService;
    }

    @GetMapping("/{tenantCode}/summary")
    public Map<String, Object> summary(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode,
                                       @RequestParam(defaultValue = "en") String locale) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return funnelTrackingService.summary(tenant.getId(), locale);
    }

    @PostMapping("/{tenantCode}/aware")
    public Map<String, Object> aware(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        funnelTrackingService.trackAware(tenant, body.get("utmSource"), body.get("utmCampaign"), body.get("locale"));
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("status", "ok");
        return out;
    }

    @PostMapping("/{tenantCode}/convert")
    public Map<String, Object> convert(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String waUser = body.get("waUser");
        leadConversionService.markConverted(tenant.getId(), waUser);
        funnelTrackingService.trackConverted(tenant, waUser, tenant.getLocale());
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("status", "converted");
        return out;
    }

    @GetMapping("/{tenantCode}/builder")
    public Map<String, Object> builder(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode) {
        portalAuthService.requireTenant(authorization, tenantCode);
        return funnelBuilderService.view(tenantCode);
    }

    @GetMapping("/{tenantCode}/builder/events")
    public ResponseEntity<Map<String, Object>> builderEvents(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestParam String step,
            @RequestParam(required = false, defaultValue = "") String q,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return ResponseEntity.ok(funnelBuilderService.events(tenant.getCode(), step, q, page, size));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PostMapping("/{tenantCode}/builder/refresh-insights")
    public Map<String, Object> refreshInsights(@RequestHeader(value = "Authorization", required = false) String authorization,
                                               @PathVariable String tenantCode) {
        portalAuthService.requireTenant(authorization, tenantCode);
        return funnelBuilderService.refreshInsights(tenantCode);
    }

    @PostMapping("/{tenantCode}/template")
    public ResponseEntity<Map<String, Object>> template(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                        @PathVariable String tenantCode,
                                                        @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return ResponseEntity.ok(funnelBuilderService.selectTemplate(tenant.getCode(), body.get("template")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PostMapping("/{tenantCode}/strategy")
    public ResponseEntity<Map<String, Object>> strategy(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                        @PathVariable String tenantCode,
                                                        @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return ResponseEntity.ok(funnelBuilderService.addStrategy(tenant.getCode(), body.get("stage"), body.get("prompt"), body.get("mode")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PutMapping("/{tenantCode}/strategy/{id}")
    public ResponseEntity<Map<String, Object>> updateStrategy(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                              @PathVariable String tenantCode,
                                                              @PathVariable String id,
                                                              @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return ResponseEntity.ok(funnelBuilderService.updateStrategy(tenant.getCode(), id, body.get("title"), body.get("prompt")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @DeleteMapping("/{tenantCode}/strategy/{id}")
    public ResponseEntity<Map<String, Object>> deleteStrategy(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                              @PathVariable String tenantCode,
                                                              @PathVariable String id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return ResponseEntity.ok(funnelBuilderService.deleteStrategy(tenant.getCode(), id));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    private static Map<String, Object> error(String message) {
        Map<String, Object> err = new HashMap<String, Object>();
        err.put("message", message);
        return err;
    }
}
