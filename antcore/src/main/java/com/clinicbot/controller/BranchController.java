package com.clinicbot.controller;

import com.clinicbot.domain.Branch;
import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.BranchService;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/branches")
public class BranchController {
    private final BranchService branches;
    private final PortalAuthService auth;
    private final PortalAccessService access;

    public BranchController(BranchService branches, PortalAuthService auth, PortalAccessService access) {
        this.branches = branches; this.auth = auth; this.access = access;
    }

    @GetMapping("/{tenantCode}")
    public Map<String, Object> overview(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable String tenantCode,
                                        @RequestParam(required = false) Long branchId) {
        Tenant tenant = auth.requireTenant(authorization, tenantCode);
        PortalUser actor = auth.findSessionUser(authorization);
        return branches.overview(tenant, actor, admin(actor), branchId);
    }

    @PostMapping("/{tenantCode}")
    public Map<String, Object> save(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable String tenantCode,
                                    @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = auth.requireTenant(authorization, tenantCode);
        PortalUser actor = auth.findSessionUser(authorization);
        if (!admin(actor)) throw new PortalForbiddenException("Only the company owner or admin can manage branches.");
        Branch saved = branches.save(tenant, body == null ? Collections.emptyMap() : body);
        return branches.overview(tenant, actor, true, saved.getId());
    }

    @PostMapping("/{tenantCode}/staff")
    public Map<String, Object> staff(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode,
                                     @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = auth.requireTenant(authorization, tenantCode);
        PortalUser actor = auth.findSessionUser(authorization);
        if (!admin(actor)) throw new PortalForbiddenException("Only the company owner or admin can assign staff to branches.");
        Map<String, Object> safe = body == null ? Collections.emptyMap() : body;
        Long userId = safe.get("userId") instanceof Number ? ((Number) safe.get("userId")).longValue()
                : Long.parseLong(String.valueOf(safe.get("userId")));
        List<Long> ids = new ArrayList<>();
        if (safe.get("branchIds") instanceof List) {
            for (Object v : (List<?>) safe.get("branchIds")) ids.add(Long.parseLong(String.valueOf(v)));
        }
        branches.assignStaff(tenant, userId, ids);
        return branches.overview(tenant, actor, true, null);
    }

    @PostMapping("/{tenantCode}/channel")
    public Map<String, Object> channel(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable String tenantCode,
                                       @RequestBody(required = false) Map<String, Object> body) {
        Tenant tenant = auth.requireTenant(authorization, tenantCode);
        PortalUser actor = auth.findSessionUser(authorization);
        if (!admin(actor)) throw new PortalForbiddenException("Only the company owner or admin can change branch channels.");
        Map<String, Object> safe = body == null ? Collections.emptyMap() : body;
        Long branchId = safe.get("branchId") == null ? null : Long.parseLong(String.valueOf(safe.get("branchId")));
        branches.toggleChannel(tenant, branchId, String.valueOf(safe.get("key")),
                Boolean.parseBoolean(String.valueOf(safe.get("on"))));
        return branches.overview(tenant, actor, true, branchId);
    }

    private boolean admin(PortalUser actor) {
        return actor != null && access.canManageUsers(actor);
    }
}
