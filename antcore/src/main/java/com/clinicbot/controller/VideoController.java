package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.TenantService;
import com.clinicbot.service.VideoJobService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/video")
public class VideoController {

    private final TenantService tenantService;
    private final VideoJobService videoJobService;

    public VideoController(TenantService tenantService, VideoJobService videoJobService) {
        this.tenantService = tenantService;
        this.videoJobService = videoJobService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> list(@PathVariable String tenantCode) {
        Tenant tenant = tenantService.requireByCode(tenantCode);
        return videoJobService.list(tenant);
    }

    @PostMapping
    public ResponseEntity<?> create(@RequestBody Map<String, String> body) {
        try {
            Tenant tenant = tenantService.requireByCode(body.get("tenantCode"));
            return ResponseEntity.ok(videoJobService.create(tenant, body.get("title"), body.get("prompt")));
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
