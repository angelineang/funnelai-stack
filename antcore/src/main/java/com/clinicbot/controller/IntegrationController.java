package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.IntegrationService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.http.HttpStatus;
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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Integrations hub (owner/admin only — connections hold third-party secrets).
 * Inbound webhook is public but HMAC-verified in the service.
 */
@RestController
@RequestMapping("/api/integrations")
public class IntegrationController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final IntegrationService integrations;

    public IntegrationController(PortalAuthService portalAuthService,
                                 PortalAccessService portalAccessService,
                                 IntegrationService integrations) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.integrations = integrations;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> home(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode) {
        return integrations.home(requireManager(auth, tenantCode));
    }

    @PostMapping("/{tenantCode}/connections")
    public Map<String, Object> create(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode,
                                      @RequestBody Map<String, Object> body) {
        return integrations.saveConnection(requireManager(auth, tenantCode), null, safe(body));
    }

    @PutMapping("/{tenantCode}/connections/{id}")
    public Map<String, Object> update(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode, @PathVariable Long id,
                                      @RequestBody Map<String, Object> body) {
        return integrations.saveConnection(requireManager(auth, tenantCode), id, safe(body));
    }

    @DeleteMapping("/{tenantCode}/connections/{id}")
    public Map<String, Object> delete(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode, @PathVariable Long id) {
        integrations.deleteConnection(requireManager(auth, tenantCode), id);
        return Collections.<String, Object>singletonMap("ok", Boolean.TRUE);
    }

    @PostMapping("/{tenantCode}/connections/{id}/test")
    public Map<String, Object> test(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode, @PathVariable Long id) {
        return integrations.testConnection(requireManager(auth, tenantCode), id);
    }

    @PostMapping("/{tenantCode}/connections/{id}/sync")
    public Map<String, Object> sync(@RequestHeader(value = "Authorization", required = false) String auth,
                                    @PathVariable String tenantCode, @PathVariable Long id,
                                    @RequestBody(required = false) Map<String, Object> body) {
        Object action = safe(body).get("action");
        return integrations.sync(requireManager(auth, tenantCode), id,
                action == null ? null : String.valueOf(action));
    }

    @PostMapping("/{tenantCode}/connections/{id}/rotate-secret")
    public Map<String, Object> rotate(@RequestHeader(value = "Authorization", required = false) String auth,
                                      @PathVariable String tenantCode, @PathVariable Long id) {
        return integrations.rotateWebhookSecret(requireManager(auth, tenantCode), id);
    }

    @PostMapping("/{tenantCode}/logs/{logId}/retry")
    public Map<String, Object> retry(@RequestHeader(value = "Authorization", required = false) String auth,
                                     @PathVariable String tenantCode, @PathVariable Long logId) {
        return integrations.retryLog(requireManager(auth, tenantCode), logId);
    }

    @PostMapping("/{tenantCode}/api-keys")
    public Map<String, Object> createKey(@RequestHeader(value = "Authorization", required = false) String auth,
                                         @PathVariable String tenantCode,
                                         @RequestBody Map<String, Object> body) {
        return integrations.createApiKey(requireManager(auth, tenantCode), safe(body));
    }

    @PostMapping("/{tenantCode}/api-keys/{id}/revoke")
    public Map<String, Object> revokeKey(@RequestHeader(value = "Authorization", required = false) String auth,
                                         @PathVariable String tenantCode, @PathVariable Long id) {
        return integrations.revokeApiKey(requireManager(auth, tenantCode), id);
    }

    /** Public inbound webhook (Zapier etc.) — HMAC signature verified in service. */
    @PostMapping("/inbound/{connectionId}")
    public ResponseEntity<Map<String, Object>> inbound(
            @PathVariable Long connectionId,
            @RequestBody(required = false) String rawBody,
            @RequestHeader(value = "X-Antcore-Signature", required = false) String signature,
            @RequestHeader(value = "X-Antcore-Token", required = false) String token) {
        try {
            return ResponseEntity.ok(integrations.inbound(connectionId, rawBody, signature, token));
        } catch (SecurityException e) {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("ok", Boolean.FALSE);
            body.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
        }
    }

    private Tenant requireManager(String auth, String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser user = portalAuthService.findSessionUser(auth);
        if (user == null || !(portalAccessService.isSuperuser(user)
                || portalAccessService.canManageUsers(user))) {
            throw new PortalForbiddenException("Only the company owner/admin can manage integrations.");
        }
        return tenant;
    }

    private Map<String, Object> safe(Map<String, Object> body) {
        return body == null ? new LinkedHashMap<String, Object>() : body;
    }
}
