package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.service.LlmModelConfigService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Superuser-only platform LLM model ids stored in platform_setting.llm_models.
 *
 * GET  /api/admin/llm-models
 * PUT  /api/admin/llm-models  body: { "models": { "claude": "claude-haiku-4-5", ... } }
 *      Empty string clears that provider back to the env / yml default.
 */
@RestController
@RequestMapping("/api/admin/llm-models")
public class LlmModelController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final LlmModelConfigService llmModelConfigService;

    public LlmModelController(PortalAuthService portalAuthService,
                              PortalAccessService portalAccessService,
                              LlmModelConfigService llmModelConfigService) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.llmModelConfigService = llmModelConfigService;
    }

    @GetMapping
    public Map<String, Object> getModels(@RequestHeader(value = "Authorization", required = false) String authorization) {
        requireSuperuser(authorization);
        return wrap(llmModelConfigService.platformModelsView());
    }

    @PutMapping
    public ResponseEntity<Map<String, Object>> saveModels(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> body) {
        requireSuperuser(authorization);
        try {
            Map<String, String> updates = parseModels(body);
            llmModelConfigService.savePlatformModels(updates);
            return ResponseEntity.ok(wrap(llmModelConfigService.platformModelsView()));
        } catch (IllegalArgumentException ex) {
            Map<String, Object> err = new HashMap<String, Object>();
            err.put("message", ex.getMessage());
            return ResponseEntity.badRequest().body(err);
        }
    }

    private void requireSuperuser(String authorization) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        if (!portalAccessService.isSuperuser(actor)) {
            throw new PortalForbiddenException("Only the platform superuser can access this.");
        }
    }

    private Map<String, Object> wrap(List<Map<String, String>> models) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("models", models);
        out.put("note", "Blank saved value uses the env / application.yml default for that provider.");
        return out;
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> parseModels(Map<String, Object> body) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (body == null) {
            return out;
        }
        Object modelsObj = body.get("models");
        if (!(modelsObj instanceof Map)) {
            return out;
        }
        for (Map.Entry<String, Object> entry : ((Map<String, Object>) modelsObj).entrySet()) {
            String provider = entry.getKey();
            Object value = entry.getValue();
            out.put(provider, value == null ? "" : String.valueOf(value));
        }
        return out;
    }
}
