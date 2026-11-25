package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.TenantService;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/tenants")
public class TenantController {

    private final TenantService tenantService;

    public TenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping
    public Tenant create(@RequestBody Map<String, String> body) {
        return tenantService.createClinic(
                body.get("code"),
                body.get("name"),
                body.get("whatsappFrom"),
                body.get("locale"),
                body.get("billingEmail"),
                body.get("personaPrompt")
        );
    }

    @GetMapping("/{code}")
    public Map<String, Object> get(@PathVariable String code) {
        Tenant t = tenantService.requireByCode(code);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("code", t.getCode());
        out.put("name", t.getName());
        out.put("locale", t.getLocale());
        out.put("plan", t.getSubscriptionPlan());
        out.put("status", t.getSubscriptionStatus());
        out.put("whatsappFrom", t.getWhatsappFrom());
        return out;
    }
}
