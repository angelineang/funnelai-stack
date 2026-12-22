package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.CompanyModelKeyService;
import com.clinicbot.service.EngineStackService;
import com.clinicbot.service.LlmChatService;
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

/**
 * AI Engine Hub. Mode (Smart Routing vs BYOK) and company keys are owner/admin
 * only; staff see the engine list with no key fields.
 */
@RestController
@RequestMapping("/api/engines")
public class EngineController {

    private final PortalAuthService portalAuthService;
    private final EngineStackService engineStackService;
    private final LlmChatService llmChatService;
    private final CompanyModelKeyService companyModelKeyService;

    public EngineController(PortalAuthService portalAuthService, EngineStackService engineStackService,
                            LlmChatService llmChatService, CompanyModelKeyService companyModelKeyService) {
        this.portalAuthService = portalAuthService;
        this.engineStackService = engineStackService;
        this.llmChatService = llmChatService;
        this.companyModelKeyService = companyModelKeyService;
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
            return badRequest(ex);
        }
    }

    /** Explicit mode switch: { "mode": "PLATFORM" } Smart Routing, or { "mode": "BYOK" }. */
    @PutMapping("/{tenantCode}/mode")
    public ResponseEntity<Map<String, Object>> switchMode(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireModelKeyEditor(authorization, tenantCode);
        try {
            Map<String, Object> saved = engineStackService.switchMode(
                    tenant.getCode(), body == null ? null : body.get("mode"),
                    portalAuthService.actorLabel(authorization));
            saved.put("canEditKeys", Boolean.TRUE);
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException ex) {
            return badRequest(ex);
        }
    }

    /** BYOK per-task primary provider: { "stage": "PHOTO", "provider": "gemini" } ("" = auto). */
    @PutMapping("/{tenantCode}/routing-pref")
    public ResponseEntity<Map<String, Object>> routingPref(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireModelKeyEditor(authorization, tenantCode);
        try {
            Map<String, Object> saved = engineStackService.saveRoutingPreference(
                    tenant.getCode(),
                    body == null ? null : body.get("stage"),
                    body == null ? null : body.get("provider"),
                    portalAuthService.actorLabel(authorization));
            saved.put("canEditKeys", Boolean.TRUE);
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException ex) {
            return badRequest(ex);
        }
    }

    /**
     * Stores this company's key (encrypted), then auto-tests it. The response has
     * a mask and test status, never the key. Saving never flips the mode.
     */
    @PutMapping("/{tenantCode}/keys/{provider}")
    public ResponseEntity<Map<String, Object>> saveKey(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @PathVariable String provider,
            @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireModelKeyEditor(authorization, tenantCode);
        String apiKey = body == null ? null : body.get("apiKey");
        try {
            String actor = portalAuthService.actorLabel(authorization);
            engineStackService.saveCompanyKey(tenant.getCode(), provider, apiKey, actor);
            Map<String, Object> test = llmChatService.testCompanyKey(tenant, provider);
            companyModelKeyService.audit(tenant.getId(), actor, "KEY_TEST", provider,
                    LlmChatService.keySourceOf(tenant),
                    "auto-test on save: " + test.get("status"));
            Map<String, Object> saved = engineStackService.stack(tenant.getCode(), true);
            saved.put("canEditKeys", Boolean.TRUE);
            saved.put("keyTest", test);
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return badRequest(ex);
        }
    }

    /** Tests the saved key for one provider and records Valid/Invalid/Quota status. */
    @PostMapping("/{tenantCode}/keys/{provider}/test")
    public ResponseEntity<Map<String, Object>> testKey(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @PathVariable String provider) {
        Tenant tenant = portalAuthService.requireModelKeyEditor(authorization, tenantCode);
        if (!CompanyModelKeyService.isProvider(provider)) {
            return badRequest(new IllegalArgumentException("That model does not take a company key."));
        }
        Map<String, Object> test = llmChatService.testCompanyKey(tenant, provider);
        companyModelKeyService.audit(tenant.getId(), portalAuthService.actorLabel(authorization),
                "KEY_TEST", provider, LlmChatService.keySourceOf(tenant),
                String.valueOf(test.get("status")));
        Map<String, Object> saved = engineStackService.stack(tenant.getCode(), true);
        saved.put("canEditKeys", Boolean.TRUE);
        saved.put("keyTest", test);
        return ResponseEntity.ok(saved);
    }

    /** Drops this company's key. Mode is unchanged. */
    @DeleteMapping("/{tenantCode}/keys/{provider}")
    public Map<String, Object> clearKey(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode,
                                        @PathVariable String provider) {
        Tenant tenant = portalAuthService.requireModelKeyEditor(authorization, tenantCode);
        Map<String, Object> saved = engineStackService.clearCompanyKey(
                tenant.getCode(), provider, portalAuthService.actorLabel(authorization));
        saved.put("canEditKeys", Boolean.TRUE);
        return saved;
    }

    private ResponseEntity<Map<String, Object>> badRequest(RuntimeException ex) {
        Map<String, Object> err = new HashMap<String, Object>();
        err.put("message", ex.getMessage());
        return ResponseEntity.badRequest().body(err);
    }

    /** Staff get the engine list with no companyKey field. Owners and admins get a mask. */
    private Map<String, Object> view(String authorization, String tenantCode) {
        boolean editor = portalAuthService.canEditModelKeys(authorization);
        Map<String, Object> body = engineStackService.stack(tenantCode, editor);
        body.put("canEditKeys", editor ? Boolean.TRUE : Boolean.FALSE);
        return body;
    }
}
