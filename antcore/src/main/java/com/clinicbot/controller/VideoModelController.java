package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.VideoModelConfigService;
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
 * Superuser-only platform video model ids (Runway Dev) in platform_setting.video_models.
 *
 * GET  /api/admin/video-models
 * PUT  /api/admin/video-models  body: { "models": { "kling": "kling_4", ... } }
 */
@RestController
@RequestMapping("/api/admin/video-models")
public class VideoModelController {

    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final VideoModelConfigService videoModelConfigService;

    public VideoModelController(PortalAuthService portalAuthService,
                                PortalAccessService portalAccessService,
                                VideoModelConfigService videoModelConfigService) {
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.videoModelConfigService = videoModelConfigService;
    }

    @GetMapping
    public Map<String, Object> getModels(@RequestHeader(value = "Authorization", required = false) String authorization) {
        requireSuperuser(authorization);
        return wrap(videoModelConfigService.platformModelsView());
    }

    @PutMapping
    public ResponseEntity<Map<String, Object>> saveModels(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> body) {
        requireSuperuser(authorization);
        try {
            videoModelConfigService.savePlatformModels(parseModels(body));
            return ResponseEntity.ok(wrap(videoModelConfigService.platformModelsView()));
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
        out.put("note", "Blank saved value uses the built-in default model for that engine on Runway Dev.");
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
            Object value = entry.getValue();
            out.put(entry.getKey(), value == null ? "" : String.valueOf(value));
        }
        return out;
    }
}
