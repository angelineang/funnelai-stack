package com.clinicbot.controller;

import com.clinicbot.service.TenantService;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/voice")
public class VoiceController {

    private final TenantService tenantService;

    public VoiceController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    @PostMapping("/{tenantCode}/call")
    public Map<String, Object> call(@PathVariable String tenantCode) {
        tenantService.requireByCode(tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("sent", Boolean.FALSE);
        out.put("voiceKeyStored", Boolean.FALSE);
        out.put("message", "No voice provider key is stored. A call is not sent.");
        return out;
    }
}
