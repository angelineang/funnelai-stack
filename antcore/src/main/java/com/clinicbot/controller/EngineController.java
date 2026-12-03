package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.EngineStackService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/engines")
public class EngineController {

    private final PortalAuthService portalAuthService;
    private final EngineStackService engineStackService;

    public EngineController(PortalAuthService portalAuthService, EngineStackService engineStackService) {
        this.portalAuthService = portalAuthService;
        this.engineStackService = engineStackService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> stack(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return engineStackService.stack(tenant.getCode());
    }

    @PostMapping("/{tenantCode}")
    public ResponseEntity<Map<String, Object>> assign(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                      @PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return ResponseEntity.ok(engineStackService.assign(tenant.getCode(), body.get("role"), body.get("engineId")));
        } catch (IllegalArgumentException ex) {
            Map<String, Object> err = new HashMap<String, Object>();
            err.put("message", ex.getMessage());
            return ResponseEntity.badRequest().body(err);
        }
    }
}
