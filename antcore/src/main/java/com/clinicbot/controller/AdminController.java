package com.clinicbot.controller;

import com.clinicbot.service.AdminDirectoryService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.domain.PortalUser;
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
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.directory(actor);
    }

    @PostMapping("/companies")
    public Map<String, Object> createCompany(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @RequestBody Map<String, String> body) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.createCompany(body.get("code"), body.get("name"), actor);
    }

    @PutMapping("/companies/{code}")
    public Map<String, Object> updateCompany(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @PathVariable String code,
                                             @RequestBody Map<String, String> body) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.updateCompany(code, body.get("name"), actor);
    }

    @DeleteMapping("/companies/{code}")
    public Map<String, Object> deleteCompany(@RequestHeader(value = "Authorization", required = false) String authorization,
                                             @PathVariable String code) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.deleteCompany(code, actor);
    }

    @PostMapping("/roles")
    public Map<String, Object> createRole(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @RequestBody Map<String, String> body) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.createRole(body.get("company"), body.get("code"), body.get("name"), actor);
    }

    @PutMapping("/roles/{roleId}")
    public Map<String, Object> updateRole(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable Long roleId,
                                          @RequestBody Map<String, String> body) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.updateRole(roleId, body.get("name"), actor);
    }

    @DeleteMapping("/roles/{roleId}")
    public Map<String, Object> deleteRole(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable Long roleId) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.deleteRole(roleId, actor);
    }

    @PutMapping("/roles/{roleId}/permissions")
    public Map<String, Object> savePermissions(@RequestHeader(value = "Authorization", required = false) String authorization,
                                               @PathVariable Long roleId,
                                               @RequestBody Map<String, Object> body) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.savePermissions(roleId, stringList(body.get("permissions")), actor);
    }

    @PostMapping("/users")
    public Map<String, Object> createUser(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @RequestBody Map<String, String> body) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.createUser(
                body.get("login"),
                body.get("name"),
                body.get("password"),
                body.get("company"),
                body.get("role"),
                actor
        );
    }

    @PutMapping("/users")
    public Map<String, Object> updateUser(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @RequestBody Map<String, String> body) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.updateUser(
                body.get("login"),
                body.get("name"),
                body.get("password"),
                body.get("company"),
                body.get("role"),
                actor
        );
    }

    @DeleteMapping("/users")
    public Map<String, Object> deleteUser(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @RequestParam("login") String login) {
        PortalUser actor = portalAuthService.requireAdmin(authorization);
        return adminDirectoryService.deleteUser(login, actor);
    }

    @SuppressWarnings("unchecked")
    private static List<String> stringList(Object value) {
        if (!(value instanceof List)) {
            return null;
        }
        return (List<String>) value;
    }
}
