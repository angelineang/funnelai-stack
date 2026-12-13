package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.VideoJobService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/video")
public class VideoController {

    private final PortalAuthService portalAuthService;
    private final VideoJobService videoJobService;

    public VideoController(PortalAuthService portalAuthService, VideoJobService videoJobService) {
        this.portalAuthService = portalAuthService;
        this.videoJobService = videoJobService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> list(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return videoJobService.list(tenant);
    }

    @PostMapping
    public ResponseEntity<?> create(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, body == null ? null : body.get("tenantCode"));
        try {
            return ResponseEntity.ok(videoJobService.create(
                    tenant, body.get("title"), body.get("prompt"), body.get("engineId")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    private static Map<String, Object> error(String message) {
        Map<String, Object> err = new HashMap<String, Object>();
        err.put("message", message);
        return err;
    }
}
