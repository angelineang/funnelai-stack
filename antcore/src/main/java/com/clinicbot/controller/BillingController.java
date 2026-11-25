package com.clinicbot.controller;

import com.clinicbot.domain.SubscriptionPlan;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.SubscriptionBillingService;
import com.clinicbot.service.TenantService;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/billing")
public class BillingController {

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
    public Map<String, Object> checkout(@RequestBody Map<String, String> body) {
        String tenantCode = body.get("tenantCode");
        SubscriptionPlan plan = SubscriptionPlan.valueOf(body.getOrDefault("plan", "STARTER"));
        return subscriptionBillingService.createCheckout(tenantCode, plan);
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
