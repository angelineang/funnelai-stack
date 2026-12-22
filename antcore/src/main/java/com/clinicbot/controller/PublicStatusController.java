package com.clinicbot.controller;

import com.clinicbot.service.StatusService;
import com.clinicbot.service.VapidKeyService;

import java.util.LinkedHashMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Public status API for antcore.ai/status. No tenant data, no auth. */
@RestController
@RequestMapping("/api/public")
public class PublicStatusController {

    private final StatusService status;
    private final VapidKeyService vapid;

    public PublicStatusController(StatusService status, VapidKeyService vapid) {
        this.status = status;
        this.vapid = vapid;
    }

    /** Public VAPID public key (browsers need it to subscribe). Never the private key. */
    @GetMapping("/vapid-public-key")
    public Map<String, Object> vapidPublicKey() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        Map<String, Object> status = vapid.status();
        out.put("configured", status.get("configured"));
        out.put("vapidPublicKey", status.get("vapidPublicKey"));
        out.put("vapidSource", status.get("vapidSource"));
        return out;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return status.publicStatus();
    }
}
