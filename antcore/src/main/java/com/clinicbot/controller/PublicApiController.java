package com.clinicbot.controller;

import com.clinicbot.domain.PublicApiKey;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.IntegrationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Public API v1 — API-key auth, per-key scopes + rate limit. Docs are public. */
@RestController
@RequestMapping("/api/public/v1")
public class PublicApiController {

    private final IntegrationService integrations;

    public PublicApiController(IntegrationService integrations) {
        this.integrations = integrations;
    }

    @GetMapping("/docs")
    public Map<String, Object> docs() {
        return integrations.apiDocs();
    }

    @GetMapping("/leads")
    public ResponseEntity<Map<String, Object>> leads(
            @RequestHeader(value = "X-Api-Key", required = false) String apiKey,
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(required = false, defaultValue = "50") int limit) {
        try {
            Tenant tenant = tenant(apiKey, auth, "leads:read");
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("leads", integrations.publicLeads(tenant, limit));
            return ResponseEntity.ok(out);
        } catch (SecurityException e) {
            return error(HttpStatus.UNAUTHORIZED, e);
        } catch (IntegrationService.RateLimitException e) {
            return error(HttpStatus.TOO_MANY_REQUESTS, e);
        }
    }

    @PostMapping("/leads")
    public ResponseEntity<Map<String, Object>> createLead(
            @RequestHeader(value = "X-Api-Key", required = false) String apiKey,
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = tenant(apiKey, auth, "leads:write");
            return ResponseEntity.ok(integrations.publicCreateLead(tenant,
                    body == null ? new LinkedHashMap<String, Object>() : body));
        } catch (SecurityException e) {
            return error(HttpStatus.UNAUTHORIZED, e);
        } catch (IntegrationService.RateLimitException e) {
            return error(HttpStatus.TOO_MANY_REQUESTS, e);
        }
    }

    @GetMapping("/bookings")
    public ResponseEntity<Map<String, Object>> bookings(
            @RequestHeader(value = "X-Api-Key", required = false) String apiKey,
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestParam(required = false, defaultValue = "50") int limit) {
        try {
            Tenant tenant = tenant(apiKey, auth, "bookings:read");
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("bookings", integrations.publicBookings(tenant, limit));
            return ResponseEntity.ok(out);
        } catch (SecurityException e) {
            return error(HttpStatus.UNAUTHORIZED, e);
        } catch (IntegrationService.RateLimitException e) {
            return error(HttpStatus.TOO_MANY_REQUESTS, e);
        }
    }

    @PostMapping("/bookings")
    public ResponseEntity<Map<String, Object>> createBooking(
            @RequestHeader(value = "X-Api-Key", required = false) String apiKey,
            @RequestHeader(value = "Authorization", required = false) String auth,
            @RequestBody Map<String, Object> body) {
        try {
            Tenant tenant = tenant(apiKey, auth, "bookings:write");
            return ResponseEntity.ok(integrations.publicCreateBooking(tenant,
                    body == null ? new LinkedHashMap<String, Object>() : body));
        } catch (SecurityException e) {
            return error(HttpStatus.UNAUTHORIZED, e);
        } catch (IntegrationService.RateLimitException e) {
            return error(HttpStatus.TOO_MANY_REQUESTS, e);
        } catch (IllegalArgumentException e) {
            return error(HttpStatus.BAD_REQUEST, e);
        }
    }

    private Tenant tenant(String apiKey, String auth, String scope) {
        String raw = apiKey;
        if ((raw == null || raw.trim().isEmpty()) && auth != null
                && auth.trim().toLowerCase().startsWith("bearer ")) {
            raw = auth.trim().substring(7);
        }
        PublicApiKey key = integrations.authenticate(raw, scope);
        return integrations.tenantOf(key);
    }

    private ResponseEntity<Map<String, Object>> error(HttpStatus status, RuntimeException e) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("ok", Boolean.FALSE);
        body.put("message", e.getMessage());
        return ResponseEntity.status(status).body(body);
    }
}
