package com.clinicbot.controller;

import com.clinicbot.domain.SubscriptionPlan;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.SubscriptionBillingService;
import com.clinicbot.service.TenantService;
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
    private final TenantService tenantService;

    public BillingController(SubscriptionBillingService subscriptionBillingService,
                             TenantService tenantService) {
        this.subscriptionBillingService = subscriptionBillingService;
        this.tenantService = tenantService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> status(@PathVariable String tenantCode) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        return subscriptionBillingService.status(tenant);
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
    public ResponseEntity<Map<String, Object>> checkout(@RequestBody Map<String, String> body) {
        try {
            String tenantCode = body.get("tenantCode");
            String planName = body.get("plan");
            if (planName == null || planName.trim().length() == 0) {
                planName = "STARTER";
            }
            SubscriptionPlan plan = SubscriptionPlan.valueOf(planName.trim());
            return ResponseEntity.ok(subscriptionBillingService.createCheckout(tenantCode, plan));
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
