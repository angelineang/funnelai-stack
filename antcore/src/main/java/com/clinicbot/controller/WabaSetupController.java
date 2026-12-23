package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.WabaSetupService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * Customer WABA setup (company owner/admin only, tenant-isolated):
 * Embedded Signup or manual ids + encrypted token, templates sync,
 * webhook subscribe, test send. Token values are never returned.
 */
@RestController
@RequestMapping("/api/whatsapp")
public class WabaSetupController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final WabaSetupService waba;

    public WabaSetupController(PortalAuthService portalAuthService,
                               PortalAccessService portalAccessService,
                               WabaSetupService waba) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.waba = waba;
    }

    private Tenant requireCompanyAdmin(String authorization, String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        PortalUser actor = portalAuthService.findSessionUser(authorization);
        if (actor == null || !portalAccessService.canManageUsers(actor)) {
            throw new PortalForbiddenException(
                    "Only the company owner or admin can manage WhatsApp setup.");
        }
        return tenant;
    }

    @GetMapping("/{tenantCode}/setup")
    public Map<String, Object> status(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode) {
        return waba.status(requireCompanyAdmin(authorization, tenantCode));
    }

    @PostMapping("/{tenantCode}/setup/manual")
    public ResponseEntity<?> saveManual(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireCompanyAdmin(authorization, tenantCode);
        try {
            return ResponseEntity.ok(waba.saveManual(tenant, body));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        }
    }

    @PostMapping("/{tenantCode}/setup/embedded")
    public ResponseEntity<?> finishEmbedded(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireCompanyAdmin(authorization, tenantCode);
        try {
            return ResponseEntity.ok(waba.finishEmbeddedSignup(tenant, body));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        }
    }

    @PostMapping("/{tenantCode}/setup/webhook-subscribe")
    public ResponseEntity<?> subscribeWebhook(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode) {
        Tenant tenant = requireCompanyAdmin(authorization, tenantCode);
        try {
            return ResponseEntity.ok(waba.subscribeWebhook(tenant));
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        }
    }

    @PostMapping("/{tenantCode}/setup/templates-sync")
    public ResponseEntity<?> syncTemplates(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode) {
        Tenant tenant = requireCompanyAdmin(authorization, tenantCode);
        try {
            return ResponseEntity.ok(waba.syncTemplates(tenant));
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        }
    }

    @PostMapping("/{tenantCode}/setup/test-send")
    public ResponseEntity<?> testSend(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireCompanyAdmin(authorization, tenantCode);
        try {
            return ResponseEntity.ok(waba.testSend(tenant, body));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        }
    }

    private ResponseEntity<?> error(HttpStatus status, String message) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("error", message);
        return ResponseEntity.status(status).body(out);
    }
}
