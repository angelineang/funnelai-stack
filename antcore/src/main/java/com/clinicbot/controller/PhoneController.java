package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PhoneBookingService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/phone")
public class PhoneController {

    private final PortalAuthService portalAuthService;
    private final PhoneBookingService phoneBookingService;

    public PhoneController(PortalAuthService portalAuthService, PhoneBookingService phoneBookingService) {
        this.portalAuthService = portalAuthService;
        this.phoneBookingService = phoneBookingService;
    }

    /** Books a slot from a call transcript. Body: caller, transcript. */
    @PostMapping("/{tenantCode}/calls")
    public Map<String, Object> book(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode,
                                    @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String caller = body == null ? "" : body.get("caller");
        String transcript = body == null ? "" : body.get("transcript");
        return phoneBookingService.book(tenant, caller, transcript);
    }
}
