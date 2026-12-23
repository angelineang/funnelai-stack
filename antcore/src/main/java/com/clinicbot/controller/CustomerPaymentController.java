package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.CustomerPaymentService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Customer payments (deposit/full) into the tenant's own Stripe account.
 * Portal endpoints are tenant-scoped; the generic webhook is public but
 * Stripe signature-verified, tenant resolved from metadata/account.
 * Secrets are write-only: never returned.
 */
@RestController
@RequestMapping("/api/payments")
public class CustomerPaymentController {

    private final CustomerPaymentService payments;
    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;

    public CustomerPaymentController(CustomerPaymentService payments,
                                     PortalAuthService portalAuthService,
                                     PortalAccessService portalAccessService) {
        this.payments = payments;
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> list(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = payments.list(tenant);
        out.put("canManageStripe", Boolean.valueOf(canManage(authorization)));
        return out;
    }

    @GetMapping("/{tenantCode}/config")
    public Map<String, Object> config(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = payments.configStatus(tenant);
        out.put("canManageStripe", Boolean.valueOf(canManage(authorization)));
        return out;
    }

    /** Save tenant Stripe keys (owner/admin). Keys are encrypted, never echoed back. */
    @PostMapping("/{tenantCode}/config")
    public ResponseEntity<Map<String, Object>> saveConfig(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (!canManage(authorization)) {
            throw new PortalForbiddenException("Only the company owner or admin can change Stripe payment settings.");
        }
        try {
            Map<String, Object> safe = body == null ? new HashMap<String, Object>() : body;
            List<String> methods = null;
            if (safe.get("methods") instanceof List) {
                methods = new ArrayList<String>();
                for (Object item : (List<?>) safe.get("methods")) {
                    methods.add(String.valueOf(item));
                }
            }
            Integer depositPercent = null;
            if (safe.get("depositPercent") != null && !String.valueOf(safe.get("depositPercent")).trim().isEmpty()) {
                depositPercent = Integer.valueOf(String.valueOf(safe.get("depositPercent")).trim());
            }
            Map<String, Object> out = payments.saveConfig(tenant,
                    str(safe.get("secretKey")), str(safe.get("webhookSecret")), methods, depositPercent);
            out.put("canManageStripe", Boolean.TRUE);
            return ResponseEntity.ok(out);
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    /** Save the deposit rule (owner/admin): type, amount, toggles. */
    @PostMapping("/{tenantCode}/deposit-rule")
    public ResponseEntity<Map<String, Object>> saveDepositRule(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (!canManage(authorization)) {
            throw new PortalForbiddenException("Only the company owner or admin can change the deposit rule.");
        }
        try {
            Map<String, Object> out = payments.saveDepositRule(tenant, body);
            out.put("canManageStripe", Boolean.TRUE);
            return ResponseEntity.ok(out);
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    /** Paid deposit forfeited: customer no-show. */
    @PostMapping("/{tenantCode}/{id}/no-show")
    public ResponseEntity<Map<String, Object>> noShow(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (!canManage(authorization)) {
            throw new PortalForbiddenException("Only the company owner or admin can mark a no-show.");
        }
        try {
            return ResponseEntity.ok(payments.markNoShow(tenant, id));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    /** Customer attended: refund or apply deposit per rule/choice. */
    @PostMapping("/{tenantCode}/{id}/attended")
    public ResponseEntity<Map<String, Object>> attended(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (!canManage(authorization)) {
            throw new PortalForbiddenException("Only the company owner or admin can settle a deposit on attendance.");
        }
        try {
            return ResponseEntity.ok(payments.markAttended(tenant, id,
                    body == null ? null : str(body.get("choice"))));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    @PostMapping("/{tenantCode}/config/clear")
    public Map<String, Object> clearConfig(@RequestHeader(value = "Authorization", required = false) String authorization,
                                           @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (!canManage(authorization)) {
            throw new PortalForbiddenException("Only the company owner or admin can change Stripe payment settings.");
        }
        return payments.clearConfig(tenant);
    }

    /** Create a staff-approved deposit/full payment link. */
    @PostMapping("/{tenantCode}")
    public ResponseEntity<Map<String, Object>> create(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return ResponseEntity.ok(payments.create(tenant, actorLabel(authorization), body));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    @PostMapping("/{tenantCode}/{id}/cancel")
    public ResponseEntity<Map<String, Object>> cancel(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return ResponseEntity.ok(payments.cancel(tenant, id));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    @PostMapping("/{tenantCode}/{id}/refund")
    public ResponseEntity<Map<String, Object>> refund(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (!canManage(authorization)) {
            throw new PortalForbiddenException("Only the company owner or admin can refund a payment.");
        }
        try {
            return ResponseEntity.ok(payments.refund(tenant, id, body == null ? null : body.get("amountRm")));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    /** Explicit demo only (APP_MOCK_PAYMENT). Real payments settle via webhook. */
    @PostMapping("/{tenantCode}/{id}/mock-complete")
    public ResponseEntity<Map<String, Object>> mockComplete(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return ResponseEntity.ok(payments.mockComplete(tenant, id));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    @GetMapping("/{tenantCode}/lead/{leadId}")
    public ResponseEntity<Map<String, Object>> leadHistory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @PathVariable Long leadId) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        try {
            return ResponseEntity.ok(payments.leadHistory(tenant, leadId));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    @GetMapping("/{tenantCode}/revenue")
    public Map<String, Object> revenue(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return payments.revenueSummary(tenant);
    }

    /**
     * Generic Stripe webhook for every company. Tenant is resolved in the
     * service from payment metadata / Stripe account signature. There is no
     * company-specific webhook path.
     */
    @PostMapping("/webhook/stripe")
    public ResponseEntity<Map<String, Object>> webhook(
            @RequestHeader(value = "Stripe-Signature", required = false) String signature,
            @RequestBody String payload) {
        try {
            return ResponseEntity.ok(payments.handleGenericWebhook(payload, signature));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    private boolean canManage(String authorization) {
        PortalUser actor = portalAuthService.findSessionUser(authorization);
        return actor != null && portalAccessService.canManageUsers(actor);
    }

    private String actorLabel(String authorization) {
        PortalUser actor = portalAuthService.findSessionUser(authorization);
        if (actor == null) {
            return null;
        }
        if (actor.getEmail() != null && !actor.getEmail().trim().isEmpty()) {
            return actor.getEmail().trim();
        }
        if (actor.getUsername() != null && !actor.getUsername().trim().isEmpty()) {
            return actor.getUsername().trim();
        }
        return "user#" + actor.getId();
    }

    private static String str(Object raw) {
        return raw == null ? null : String.valueOf(raw);
    }

    private ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("message", message == null || message.trim().isEmpty() ? "Payment request failed" : message);
        return ResponseEntity.status(status).body(out);
    }
}
