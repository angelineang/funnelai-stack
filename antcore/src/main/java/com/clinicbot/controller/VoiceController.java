package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.VoiceJobService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/voice")
public class VoiceController {

    private final PortalAuthService portalAuthService;
    private final VoiceJobService voiceJobService;

    public VoiceController(PortalAuthService portalAuthService, VoiceJobService voiceJobService) {
        this.portalAuthService = portalAuthService;
        this.voiceJobService = voiceJobService;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> list(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        return voiceJobService.list(tenant);
    }

    @PostMapping
    public ResponseEntity<?> create(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, body == null ? null : body.get("tenantCode"));
        try {
            return ResponseEntity.ok(voiceJobService.create(
                    tenant,
                    body == null ? null : body.get("title"),
                    body == null ? null : body.get("prompt"),
                    body == null ? null : body.get("engineId")));
        } catch (IllegalArgumentException ex) {
            Map<String, Object> err = new HashMap<String, Object>();
            err.put("message", ex.getMessage());
            return ResponseEntity.badRequest().body(err);
        }
    }

    @PostMapping("/{tenantCode}/call")
    public Map<String, Object> call(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("sent", Boolean.FALSE);
        out.put("message", "Outbound phone calls are not wired yet. Use Voice jobs for Runway text-to-speech.");
        return out;
    }
}
