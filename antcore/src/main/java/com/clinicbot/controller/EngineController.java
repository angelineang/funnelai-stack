package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.EngineStackService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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
        return view(authorization, tenant.getCode());
    }

    @PostMapping("/{tenantCode}")
    public ResponseEntity<Map<String, Object>> assign(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                      @PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            boolean editor = portalAuthService.canEditModelKeys(authorization);
            Map<String, Object> saved = engineStackService.assign(
                    tenant.getCode(), body.get("role"), body.get("engineId"), editor);
            saved.put("canEditKeys", editor ? Boolean.TRUE : Boolean.FALSE);
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException ex) {
            Map<String, Object> err = new HashMap<String, Object>();
            err.put("message", ex.getMessage());
            return ResponseEntity.badRequest().body(err);
        }
    }

    /** Stores this company's key. The response has a mask, never the key that was sent. */
    @PutMapping("/{tenantCode}/keys/{provider}")
    public Map<String, Object> saveKey(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode,
                                       @PathVariable String provider,
                                       @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireModelKeyEditor(authorization, tenantCode);
        String apiKey = body == null ? null : body.get("apiKey");
        Map<String, Object> saved = engineStackService.saveCompanyKey(tenant.getCode(), provider, apiKey);
        saved.put("canEditKeys", Boolean.TRUE);
        return saved;
    }

    /** Drops this company's key so that provider uses the platform key again. */
    @DeleteMapping("/{tenantCode}/keys/{provider}")
    public Map<String, Object> clearKey(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode,
                                        @PathVariable String provider) {
        Tenant tenant = portalAuthService.requireModelKeyEditor(authorization, tenantCode);
        Map<String, Object> saved = engineStackService.clearCompanyKey(tenant.getCode(), provider);
        saved.put("canEditKeys", Boolean.TRUE);
        return saved;
    }

    /** Staff get the engine list with no companyKey field. Owners and admins get a mask. */
    private Map<String, Object> view(String authorization, String tenantCode) {
        boolean editor = portalAuthService.canEditModelKeys(authorization);
        Map<String, Object> body = engineStackService.stack(tenantCode, editor);
        body.put("canEditKeys", editor ? Boolean.TRUE : Boolean.FALSE);
        return body;
    }
}
