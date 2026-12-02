package com.clinicbot.controller;

import com.clinicbot.service.PortalAuthService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final PortalAuthService portalAuthService;

    public AuthController(PortalAuthService portalAuthService) {
        this.portalAuthService = portalAuthService;
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        String email = body.get("email");
        String password = body.get("password");
        if (email == null || password == null || email.trim().isEmpty() || password.isEmpty()) {
            return ResponseEntity.badRequest().body(error("Email and password are required."));
        }
        Map<String, Object> session = portalAuthService.login(email.trim(), password);
        if (session == null) {
            return ResponseEntity.status(401).body(error("Email or password is wrong."));
        }
        return ResponseEntity.ok(session);
    }

    @GetMapping("/session")
    public Map<String, Object> session(@RequestHeader(value = "Authorization", required = false) String authorization) {
        portalAuthService.requireSession(authorization);
        return idleBody();
    }

    @PostMapping("/touch")
    public Map<String, Object> touch(@RequestHeader(value = "Authorization", required = false) String authorization) {
        portalAuthService.requireSession(authorization);
        return idleBody();
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        portalAuthService.logout(authorization);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        return out;
    }

    private Map<String, Object> idleBody() {
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("idleMinutes", Integer.valueOf(portalAuthService.idleMinutes()));
        return out;
    }

    private static Map<String, Object> error(String message) {
        Map<String, Object> err = new HashMap<String, Object>();
        err.put("message", message);
        return err;
    }
}
