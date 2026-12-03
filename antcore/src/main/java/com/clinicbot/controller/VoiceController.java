package com.clinicbot.controller;

import com.clinicbot.service.PortalAuthService;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/voice")
public class VoiceController {

    private final PortalAuthService portalAuthService;

    public VoiceController(PortalAuthService portalAuthService) {
        this.portalAuthService = portalAuthService;
    }

    @PostMapping("/{tenantCode}/call")
    public Map<String, Object> call(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode) {
        portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("sent", Boolean.FALSE);
        out.put("voiceKeyStored", Boolean.FALSE);
        out.put("message", "No voice provider key is stored. A call is not sent.");
        return out;
    }
}
