package com.clinicbot.controller;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.ChannelConnectService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/channels")
public class ChannelController {

    private final PortalAuthService portalAuthService;
    private final ChannelConnectService channelConnectService;

    public ChannelController(PortalAuthService portalAuthService, ChannelConnectService channelConnectService) {
        this.portalAuthService = portalAuthService;
        this.channelConnectService = channelConnectService;
    }

    @GetMapping("/{tenantCode}/{platform}/start")
    public ResponseEntity<Map<String, Object>> start(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                     @PathVariable String tenantCode,
                                                     @PathVariable String platform) {
        try {
            Tenant tenant = portalAuthService.requireChannelEditor(authorization, tenantCode);
            return ResponseEntity.ok(channelConnectService.start(tenant, platform));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    /** Pages returned by Meta when the admin manages several: portal picker list (no tokens). */
    @GetMapping("/{tenantCode}/{platform}/pages")
    public ResponseEntity<?> pendingPages(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable String tenantCode,
                                          @PathVariable String platform,
                                          @RequestParam(value = "selection", required = false) String selection) {
        try {
            Tenant tenant = portalAuthService.requireChannelEditor(authorization, tenantCode);
            List<Map<String, Object>> pages = channelConnectService.pendingPages(tenant, platform, selection);
            return ResponseEntity.ok(pages);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    /** Owner picked which Page to connect. */
    @PostMapping("/{tenantCode}/{platform}/select-page")
    public ResponseEntity<Map<String, Object>> selectPage(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                          @PathVariable String tenantCode,
                                                          @PathVariable String platform,
                                                          @RequestBody(required = false) Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireChannelEditor(authorization, tenantCode);
            return ResponseEntity.ok(channelConnectService.selectPage(
                    tenant, platform, text(body, "selection"), text(body, "pageId")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PostMapping("/{tenantCode}/whatsapp")
    public ResponseEntity<Map<String, Object>> whatsapp(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                        @PathVariable String tenantCode,
                                                        @RequestBody(required = false) Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireChannelEditor(authorization, tenantCode);
            return ResponseEntity.ok(channelConnectService.connectWhatsapp(tenant, text(body, "phoneNumberId")));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @PostMapping("/{tenantCode}/telegram")
    public ResponseEntity<Map<String, Object>> telegram(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                        @PathVariable String tenantCode,
                                                        @RequestBody(required = false) Map<String, Object> body) {
        try {
            Tenant tenant = portalAuthService.requireChannelEditor(authorization, tenantCode);
            String token = text(body, "token");
            if (token.isEmpty()) {
                token = text(body, "botToken");
            }
            return ResponseEntity.ok(channelConnectService.connectTelegram(tenant, token));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @DeleteMapping("/{tenantCode}/{platform}")
    public ResponseEntity<Map<String, Object>> disconnect(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                          @PathVariable String tenantCode,
                                                          @PathVariable String platform) {
        try {
            Tenant tenant = portalAuthService.requireChannelEditor(authorization, tenantCode);
            return ResponseEntity.ok(channelConnectService.disconnect(tenant, platform));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(error(ex.getMessage()));
        }
    }

    @GetMapping("/callback/{platform}")
    public void callback(@PathVariable String platform,
                         @RequestParam(value = "code", required = false) String code,
                         @RequestParam(value = "auth_code", required = false) String authCode,
                         @RequestParam(value = "state", required = false) String state,
                         @RequestParam(value = "error", required = false) String error,
                         @RequestParam(value = "error_reason", required = false) String errorReason,
                         @RequestParam(value = "error_description", required = false) String errorDescription,
                         HttpServletResponse response) throws IOException {
        if (error != null && !error.trim().isEmpty()) {
            String detail = errorDescription != null && !errorDescription.trim().isEmpty()
                    ? errorDescription
                    : (errorReason != null && !errorReason.trim().isEmpty() ? errorReason : error);
            response.sendRedirect(channelConnectService.finishDenied(platform, error, detail));
            return;
        }
        String granted = code == null || code.trim().isEmpty() ? authCode : code;
        String next = channelConnectService.finish(platform, granted, state);
        response.sendRedirect(next);
    }

    private static String text(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return "";
        }
        return String.valueOf(body.get(key)).trim();
    }

    private static Map<String, Object> error(String message) {
        Map<String, Object> err = new HashMap<String, Object>();
        err.put("message", message);
        return err;
    }
}
