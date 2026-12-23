package com.clinicbot.controller;

import com.clinicbot.domain.SubscriptionPlan;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.PortalUser;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.StripePriceSyncService;
import com.clinicbot.service.SubscriptionBillingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/billing")
public class BillingController {

    private static final Logger log = LoggerFactory.getLogger(BillingController.class);

    private final SubscriptionBillingService subscriptionBillingService;
    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final StripePriceSyncService stripePriceSyncService;

    public BillingController(SubscriptionBillingService subscriptionBillingService,
                             PortalAuthService portalAuthService,
                             PortalAccessService portalAccessService,
                             StripePriceSyncService stripePriceSyncService) {
        this.subscriptionBillingService = subscriptionBillingService;
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.stripePriceSyncService = stripePriceSyncService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> status(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = subscriptionBillingService.status(tenant);
        out.put("canSyncStripePrices", Boolean.valueOf(isSuperuser(authorization)));
        out.put("canManageWalletSetup", Boolean.valueOf(canManageWalletSetup(authorization)));
        return out;
    }

    /** Wallet setup is for the company owner/admin (or platform superuser); staff never see it. */
    private boolean canManageWalletSetup(String authorization) {
        try {
            PortalUser actor = portalAuthService.requireAdmin(authorization);
            return actor != null;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private boolean isSuperuser(String authorization) {
        try {
            PortalUser actor = portalAuthService.requireAdmin(authorization);
            return portalAccessService.isSuperuser(actor);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * Admin action: find/create the Stripe MYR products/prices server-side and
     * persist their ids. Superuser only. The Stripe secret key never leaves the server.
     */
    @PostMapping("/stripe-prices/sync")
    public ResponseEntity<Map<String, Object>> syncStripePrices(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        if (!isSuperuser(authorization)) {
            throw new PortalForbiddenException("Only the platform superuser can sync Stripe prices.");
        }
        Map<String, Object> result = stripePriceSyncService.sync();
        if (result.get("error") != null && !Boolean.TRUE.equals(result.get("configured"))) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(result);
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping("/webhook")
    public Map<String, Object> webhook(@RequestBody Map<String, String> body) {
        return subscriptionBillingService.applyStatus(
                body.get("tenantCode"),
                body.getOrDefault("status", "ACTIVE"),
                body.get("plan")
        );
    }

    @PostMapping("/checkout")
    public ResponseEntity<Map<String, Object>> checkout(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                        @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, body == null ? null : body.get("tenantCode"));
        try {
            String planName = body.get("plan");
            if (planName == null || planName.trim().length() == 0) {
                planName = "STARTER";
            }
            SubscriptionPlan plan = SubscriptionPlan.valueOf(planName.trim());
            return ResponseEntity.ok(subscriptionBillingService.createCheckout(tenant.getCode(), plan, body.get("interval")));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage() == null ? "Invalid checkout" : ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("Checkout failed ({})", ex.getClass().getSimpleName());
            String message = ex.getMessage();
            if (message == null || message.trim().length() == 0) {
                message = "Unable to create checkout";
            }
            return error(HttpStatus.INTERNAL_SERVER_ERROR, message);
        }
    }

    private ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("message", message);
        return ResponseEntity.status(status).body(out);
    }

    @PostMapping("/switch")
    public ResponseEntity<Map<String, Object>> switchPlan(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                          @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, body == null ? null : body.get("tenantCode"));
        try {
            return ResponseEntity.ok(subscriptionBillingService.switchPlan(tenant, body.get("colony"), body.get("interval")));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage() == null ? "Invalid plan switch" : ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("Plan switch failed ({})", ex.getClass().getSimpleName());
            return error(HttpStatus.INTERNAL_SERVER_ERROR,
                    ex.getMessage() == null ? "Unable to switch plan" : ex.getMessage());
        }
    }

    @PostMapping("/switch/cancel")
    public ResponseEntity<Map<String, Object>> cancelSwitch(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                            @RequestBody(required = false) Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, body == null ? null : body.get("tenantCode"));
        try {
            return ResponseEntity.ok(subscriptionBillingService.cancelPendingDowngrade(tenant));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage() == null ? "No pending downgrade" : ex.getMessage());
        }
    }

    @GetMapping("/{tenantCode}/history")
    public Map<String, Object> history(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return subscriptionBillingService.history(tenant);
    }

    @PostMapping("/cancel-subscription")
    public ResponseEntity<Map<String, Object>> cancelSubscription(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                                  @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization,
                body == null ? null : String.valueOf(body.get("tenantCode")));
        try {
            boolean immediate = body != null && Boolean.TRUE.equals(body.get("immediate"));
            return ResponseEntity.ok(subscriptionBillingService.cancelSubscription(tenant, immediate));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage() == null ? "Unable to cancel" : ex.getMessage());
        }
    }

    @PostMapping("/resume-subscription")
    public ResponseEntity<Map<String, Object>> resumeSubscription(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                                  @RequestBody(required = false) Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, body == null ? null : body.get("tenantCode"));
        try {
            return ResponseEntity.ok(subscriptionBillingService.resumeSubscription(tenant));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage() == null ? "Unable to resume" : ex.getMessage());
        }
    }

    @PostMapping("/portal")
    public ResponseEntity<Map<String, Object>> portal(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                      @RequestBody(required = false) Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, body == null ? null : body.get("tenantCode"));
        try {
            return ResponseEntity.ok(subscriptionBillingService.createPortal(tenant));
        } catch (IllegalArgumentException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage() == null ? "Invalid billing portal" : ex.getMessage());
        } catch (IllegalStateException ex) {
            return error(HttpStatus.BAD_REQUEST, ex.getMessage() == null ? "Stripe is not configured" : ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("Billing portal failed ({})", ex.getClass().getSimpleName());
            String message = ex.getMessage();
            if (message == null || message.trim().length() == 0) {
                message = "Unable to open the billing portal";
            }
            return error(HttpStatus.INTERNAL_SERVER_ERROR, message);
        }
    }

    @GetMapping("/confirm")
    public Map<String, Object> confirm(@RequestParam("session_id") String sessionId) {
        return subscriptionBillingService.confirmCheckout(sessionId);
    }

    @GetMapping("/success")
    public Map<String, Object> success(@RequestParam(required = false) String tenant) {
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("status", "success");
        out.put("tenant", tenant);
        return out;
    }

    @GetMapping("/cancel")
    public Map<String, Object> cancel() {
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("status", "canceled");
        return out;
    }
}
