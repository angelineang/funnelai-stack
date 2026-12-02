package com.clinicbot.controller;

import com.clinicbot.service.AdminDirectoryService;
import com.clinicbot.service.PortalAuthService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final PortalAuthService portalAuthService;
    private final AdminDirectoryService adminDirectoryService;

    public AdminController(PortalAuthService portalAuthService, AdminDirectoryService adminDirectoryService) {
        this.portalAuthService = portalAuthService;
        this.adminDirectoryService = adminDirectoryService;
    }

    @GetMapping("/directory")
    public Map<String, Object> directory(@RequestHeader(value = "Authorization", required = false) String authorization) {
        portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.directory();
    }

    @PostMapping("/companies")
    public Map<String, Object> createCompany(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @RequestBody Map<String, String> body) {
        portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.createCompany(body.get("code"), body.get("name"));
    }

    @PostMapping("/roles")
    public Map<String, Object> createRole(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @RequestBody Map<String, String> body) {
        portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.createRole(body.get("company"), body.get("code"), body.get("name"));
    }

    @PutMapping("/roles/{roleId}/permissions")
    public Map<String, Object> savePermissions(@RequestHeader(value = "Authorization", required = false) String authorization,
                                               @PathVariable Long roleId,
                                               @RequestBody Map<String, Object> body) {
        portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.savePermissions(roleId, stringList(body.get("permissions")));
    }

    @PostMapping("/users")
    public Map<String, Object> createUser(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @RequestBody Map<String, String> body) {
        portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.createUser(
                body.get("login"),
                body.get("name"),
                body.get("password"),
                body.get("company"),
                body.get("role")
        );
    }

    @SuppressWarnings("unchecked")
    private static List<String> stringList(Object value) {
        if (!(value instanceof List)) {
            return null;
        }
        return (List<String>) value;
    }
}
