package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.FunnelBuilderService;
import com.clinicbot.service.FunnelTrackingService;
import com.clinicbot.service.LeadConversionService;
import com.clinicbot.service.TenantService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/funnel")
public class FunnelController {

    private final TenantService tenantService;
    private final FunnelTrackingService funnelTrackingService;
    private final LeadConversionService leadConversionService;
    private final FunnelBuilderService funnelBuilderService;

    public FunnelController(TenantService tenantService,
                            FunnelTrackingService funnelTrackingService,
                            LeadConversionService leadConversionService,
                            FunnelBuilderService funnelBuilderService) {
        this.tenantService = tenantService;
        this.funnelTrackingService = funnelTrackingService;
        this.leadConversionService = leadConversionService;
        this.funnelBuilderService = funnelBuilderService;
    }

    @GetMapping("/{tenantCode}/summary")
    public Map<String, Object> summary(@PathVariable String tenantCode,
                                       @RequestParam(defaultValue = "en") String locale) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        return funnelTrackingService.summary(tenant.getId(), locale);
    }

    @PostMapping("/{tenantCode}/aware")
    public Map<String, Object> aware(@PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        funnelTrackingService.trackAware(tenant, body.get("utmSource"), body.get("utmCampaign"), body.get("locale"));
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("status", "ok");
        return out;
    }

    @PostMapping("/{tenantCode}/convert")
    public Map<String, Object> convert(@PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        String waUser = body.get("waUser");
        leadConversionService.markConverted(tenant.getId(), waUser);
        funnelTrackingService.trackConverted(tenant, waUser, tenant.getLocale());
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("status", "converted");
        return out;
    }

    @GetMapping("/{tenantCode}/builder")
    public Map<String, Object> builder(@PathVariable String tenantCode) {
        return funnelBuilderService.view(tenantCode);
    }

    @PostMapping("/{tenantCode}/template")
    public ResponseEntity<Map<String, Object>> template(@PathVariable String tenantCode,
                                                        @RequestBody Map<String, String> body) {
        try {
            return ResponseEntity.ok(funnelBuilderService.selectTemplate(tenantCode, body.get("template")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PostMapping("/{tenantCode}/strategy")
    public ResponseEntity<Map<String, Object>> strategy(@PathVariable String tenantCode,
                                                        @RequestBody Map<String, String> body) {
        try {
            return ResponseEntity.ok(funnelBuilderService.addStrategy(tenantCode, body.get("stage"), body.get("prompt")));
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
