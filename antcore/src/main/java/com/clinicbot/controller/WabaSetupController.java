package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.WabaSetupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(WabaSetupController.class);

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

    /** Server-config detail (env names) is superuser-only; customers get a friendly state. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> decorate(Map<String, Object> out, String authorization) {
        PortalUser actor = portalAuthService.findSessionUser(authorization);
        boolean superuser = actor != null && portalAccessService.isSuperuser(actor);
        Object embedded = out.get("embeddedSignup");
        if (embedded instanceof Map) {
            Map<String, Object> map = (Map<String, Object>) embedded;
            map.put("viewerSuperuser", Boolean.valueOf(superuser));
            if (!superuser) {
                map.remove("missing");
            }
        }
        return out;
    }

    @GetMapping("/{tenantCode}/setup")
    public Map<String, Object> status(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode) {
        return decorate(waba.status(requireCompanyAdmin(authorization, tenantCode)), authorization);
    }

    @PostMapping("/{tenantCode}/setup/manual")
    public ResponseEntity<?> saveManual(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireCompanyAdmin(authorization, tenantCode);
        try {
            return ResponseEntity.ok(decorate(waba.saveManual(tenant, body), authorization));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        } catch (Exception ex) {
            log.error("WhatsApp setup failed tenant={}", tenantCode, ex);
            return error(HttpStatus.BAD_GATEWAY,
                    "WhatsApp setup failed on the server (" + ex.getClass().getSimpleName()
                    + "). Nothing was lost — try Connect again, or use Advanced manual setup.");
        }
    }

    @PostMapping("/{tenantCode}/setup/embedded")
    public ResponseEntity<?> finishEmbedded(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireCompanyAdmin(authorization, tenantCode);
        try {
            return ResponseEntity.ok(decorate(waba.finishEmbeddedSignup(tenant, body), authorization));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        } catch (Exception ex) {
            log.error("WhatsApp setup failed tenant={}", tenantCode, ex);
            return error(HttpStatus.BAD_GATEWAY,
                    "WhatsApp setup failed on the server (" + ex.getClass().getSimpleName()
                    + "). Nothing was lost — try Connect again, or use Advanced manual setup.");
        }
    }

    @PostMapping("/{tenantCode}/setup/webhook-subscribe")
    public ResponseEntity<?> subscribeWebhook(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode) {
        Tenant tenant = requireCompanyAdmin(authorization, tenantCode);
        try {
            return ResponseEntity.ok(decorate(waba.subscribeWebhook(tenant), authorization));
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        } catch (Exception ex) {
            log.error("WhatsApp setup failed tenant={}", tenantCode, ex);
            return error(HttpStatus.BAD_GATEWAY,
                    "WhatsApp setup failed on the server (" + ex.getClass().getSimpleName()
                    + "). Nothing was lost — try Connect again, or use Advanced manual setup.");
        }
    }

    @PostMapping("/{tenantCode}/setup/templates-sync")
    public ResponseEntity<?> syncTemplates(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode) {
        Tenant tenant = requireCompanyAdmin(authorization, tenantCode);
        try {
            return ResponseEntity.ok(decorate(waba.syncTemplates(tenant), authorization));
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        } catch (Exception ex) {
            log.error("WhatsApp setup failed tenant={}", tenantCode, ex);
            return error(HttpStatus.BAD_GATEWAY,
                    "WhatsApp setup failed on the server (" + ex.getClass().getSimpleName()
                    + "). Nothing was lost — try Connect again, or use Advanced manual setup.");
        }
    }

    @PostMapping("/{tenantCode}/setup/retry")
    public ResponseEntity<?> retryIncomplete(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode) {
        Tenant tenant = requireCompanyAdmin(authorization, tenantCode);
        try {
            return ResponseEntity.ok(decorate(waba.retryIncomplete(tenant), authorization));
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        } catch (Exception ex) {
            log.error("WhatsApp setup retry failed tenant={}", tenantCode, ex);
            return error(HttpStatus.BAD_GATEWAY,
                    "WhatsApp setup retry failed on the server (" + ex.getClass().getSimpleName()
                    + "). Nothing was lost — try Connect again, or use Advanced manual setup.");
        }
    }

    @PostMapping("/{tenantCode}/setup/test-send")
    public ResponseEntity<?> testSend(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = requireCompanyAdmin(authorization, tenantCode);
        try {
            return ResponseEntity.ok(decorate(waba.testSend(tenant, body), authorization));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.CONFLICT, ex.getMessage());
        } catch (Exception ex) {
            log.error("WhatsApp setup failed tenant={}", tenantCode, ex);
            return error(HttpStatus.BAD_GATEWAY,
                    "WhatsApp setup failed on the server (" + ex.getClass().getSimpleName()
                    + "). Nothing was lost — try Connect again, or use Advanced manual setup.");
        }
    }

    private ResponseEntity<?> error(HttpStatus status, String message) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("error", message);
        return ResponseEntity.status(status).body(out);
    }
}
