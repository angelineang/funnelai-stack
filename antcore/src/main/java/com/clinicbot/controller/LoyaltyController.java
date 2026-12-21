package com.clinicbot.controller;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.service.LoyaltyService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/loyalty")
public class LoyaltyController {

    private final PortalAuthService portalAuthService;
    private final LoyaltyService loyaltyService;
    private final LeadRepository leadRepository;

    public LoyaltyController(PortalAuthService portalAuthService,
                             LoyaltyService loyaltyService,
                             LeadRepository leadRepository) {
        this.portalAuthService = portalAuthService;
        this.loyaltyService = loyaltyService;
        this.leadRepository = leadRepository;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> get(@RequestHeader(value = "Authorization", required = false) String authorization,
                                   @PathVariable String tenantCode,
                                   @RequestParam(value = "waUser", required = false) String waUser,
                                   @RequestParam(value = "programId", required = false) String programId) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("program", loyaltyService.program(tenant));
        out.put("events", loyaltyService.events(tenant));
        if (waUser != null && !waUser.trim().isEmpty()) {
            Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser.trim()).orElse(null);
            if (lead == null) {
                throw new IllegalArgumentException("Lead not found");
            }
            out.put("card", loyaltyService.card(tenant, lead, programId));
            out.put("cards", loyaltyService.cards(tenant, lead));
            out.put("history", loyaltyService.history(tenant, lead));
        }
        return out;
    }

    @PutMapping("/{tenantCode}")
    public Map<String, Object> save(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode,
                                    @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        Object programs = body == null ? null : body.get("programs");
        if (programs instanceof java.util.List) {
            out.put("program", loyaltyService.savePrograms(tenant, (java.util.List<?>) programs));
            return out;
        }
        String name = body == null ? null : text(body.get("name"));
        Integer goal = body == null ? null : integer(body.get("goal"));
        String reward = body == null ? null : text(body.get("reward"));
        out.put("program", loyaltyService.saveProgram(tenant, name, goal, reward));
        return out;
    }

    @PostMapping("/{tenantCode}/apply")
    public Map<String, Object> apply(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode,
                                     @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String waUser = body == null ? "" : text(body.get("waUser"));
        String programId = body == null ? "" : text(body.get("programId"));
        return loyaltyService.apply(tenant, waUser, programId);
    }

    @PostMapping("/{tenantCode}/stamp")
    public Map<String, Object> stamp(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode,
                                     @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String waUser = body == null ? "" : text(body.get("waUser"));
        String programId = body == null ? "" : text(body.get("programId"));
        boolean notify = body == null || body.get("notify") == null || Boolean.parseBoolean(String.valueOf(body.get("notify")));
        return loyaltyService.stamp(tenant, waUser, programId, notify);
    }

    @PostMapping("/{tenantCode}/redeem")
    public Map<String, Object> redeem(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable String tenantCode,
                                      @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String waUser = body == null ? "" : text(body.get("waUser"));
        String programId = body == null ? "" : text(body.get("programId"));
        boolean notify = body == null || body.get("notify") == null || Boolean.parseBoolean(String.valueOf(body.get("notify")));
        return loyaltyService.redeem(tenant, waUser, programId, notify);
    }

    /** Staff removes one ACTIVE stamp card record (soft-delete); history is read-only. */
    @DeleteMapping("/{tenantCode}/card")
    public Map<String, Object> removeCard(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode,
                                          @RequestBody Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String waUser = body == null ? "" : text(body.get("waUser"));
        Long cardId = body == null ? null : longValue(body.get("cardId"));
        String programId = body == null ? "" : text(body.get("programId"));
        String month = body == null ? "" : text(body.get("month"));
        return loyaltyService.removeCard(tenant, waUser, cardId, programId, month);
    }

    private static Long longValue(Object value) {
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return null;
        }
        if (value instanceof Number) {
            return Long.valueOf(((Number) value).longValue());
        }
        return Long.valueOf(String.valueOf(value).trim());
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static Integer integer(Object value) {
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return null;
        }
        if (value instanceof Number) {
            return Integer.valueOf(((Number) value).intValue());
        }
        return Integer.valueOf(String.valueOf(value).trim());
    }
}
