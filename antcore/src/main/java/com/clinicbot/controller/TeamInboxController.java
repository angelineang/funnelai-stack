package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.TeamInboxService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Team inbox APIs for the Chatbot page. Tenant-scoped via requireTenant. */
@RestController
@RequestMapping("/api/team-inbox")
public class TeamInboxController {

    private final PortalAuthService portalAuthService;
    private final TeamInboxService teamInbox;

    public TeamInboxController(PortalAuthService portalAuthService, TeamInboxService teamInbox) {
        this.portalAuthService = portalAuthService;
        this.teamInbox = teamInbox;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> overview(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return teamInbox.overview(tenant, portalAuthService.findSessionUser(auth));
    }

    /** Body: waUser, assignedUserId (null/empty = unassign). */
    @PostMapping("/{tenantCode}/assign")
    public Map<String, Object> assign(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        PortalUser actor = portalAuthService.findSessionUser(auth);
        Map<String, Object> safe = body == null ? new LinkedHashMap<String, Object>() : body;
        return teamInbox.assign(tenant, actor, text(safe.get("waUser")),
                longOrNull(safe.get("assignedUserId")));
    }

    @GetMapping("/{tenantCode}/history")
    public Map<String, Object> history(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestParam String waUser) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("waUser", waUser);
        out.put("history", teamInbox.history(tenant.getId(), waUser));
        return out;
    }

    @PutMapping("/{tenantCode}/sla")
    public Map<String, Object> saveSla(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Object raw = body == null ? null : body.get("slaTargetMinutes");
        Integer minutes = raw instanceof Number ? Integer.valueOf(((Number) raw).intValue()) : null;
        return teamInbox.saveSlaTarget(tenant, minutes);
    }

    @PostMapping("/{tenantCode}/canned")
    public Map<String, Object> createCanned(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return teamInbox.saveCanned(tenant, portalAuthService.findSessionUser(auth), null, body);
    }

    @PutMapping("/{tenantCode}/canned/{id}")
    public Map<String, Object> updateCanned(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode, @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        return teamInbox.saveCanned(tenant, portalAuthService.findSessionUser(auth), id, body);
    }

    @DeleteMapping("/{tenantCode}/canned/{id}")
    public Map<String, Object> deleteCanned(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode, @PathVariable Long id) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        teamInbox.deleteCanned(tenant, id);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("canned", teamInbox.cannedList(tenant.getId()));
        return out;
    }

    @PostMapping("/{tenantCode}/canned/seed")
    public Map<String, Object> seedCanned(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("canned", teamInbox.seedCanned(tenant, portalAuthService.findSessionUser(auth)));
        return out;
    }

    /** Body: waUser, state viewing|typing. Returns other staff present. */
    @PostMapping("/{tenantCode}/presence")
    public Map<String, Object> presence(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        Map<String, Object> safe = body == null ? new LinkedHashMap<String, Object>() : body;
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("presence", teamInbox.heartbeat(tenant,
                portalAuthService.findSessionUser(auth),
                text(safe.get("waUser")), text(safe.get("state"))));
        return out;
    }

    @PostMapping("/{tenantCode}/presence/leave")
    public Map<String, Object> leavePresence(
            @RequestHeader(value = "Authorization", required = false) String auth,
            @PathVariable String tenantCode,
            @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = portalAuthService.requireTenant(auth, tenantCode);
        teamInbox.leavePresence(tenant, portalAuthService.findSessionUser(auth),
                body == null ? null : text(body.get("waUser")));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        return out;
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value).trim();
    }

    private static Long longOrNull(Object value) {
        if (value == null) return null;
        if (value instanceof Number) return Long.valueOf(((Number) value).longValue());
        String token = String.valueOf(value).trim();
        if (token.isEmpty() || "null".equals(token)) return null;
        try {
            return Long.valueOf(token);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Choose a staff member.");
        }
    }
}
