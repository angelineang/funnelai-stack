package com.clinicbot.service;

import com.clinicbot.domain.PortalPermission;
import com.clinicbot.domain.PortalRole;
import com.clinicbot.domain.PortalRolePermission;
import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.PortalUserRole;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.PortalPermissionRepository;
import com.clinicbot.repository.PortalRolePermissionRepository;
import com.clinicbot.repository.PortalRoleRepository;
import com.clinicbot.repository.PortalUserRepository;
import com.clinicbot.repository.PortalUserRoleRepository;
import com.clinicbot.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Companies, roles, permissions, and sign-ins for an admin. */
@Service
public class AdminDirectoryService {

    private final TenantRepository tenantRepository;
    private final TenantService tenantService;
    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final PortalRoleRepository roleRepository;
    private final PortalPermissionRepository permissionRepository;
    private final PortalRolePermissionRepository rolePermissionRepository;
    private final PortalUserRepository portalUserRepository;
    private final PortalUserRoleRepository userRoleRepository;

    public AdminDirectoryService(TenantRepository tenantRepository,
                                 TenantService tenantService,
                                 PortalAuthService portalAuthService,
                                 PortalAccessService portalAccessService,
                                 PortalRoleRepository roleRepository,
                                 PortalPermissionRepository permissionRepository,
                                 PortalRolePermissionRepository rolePermissionRepository,
                                 PortalUserRepository portalUserRepository,
                                 PortalUserRoleRepository userRoleRepository) {
        this.tenantRepository = tenantRepository;
        this.tenantService = tenantService;
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.portalUserRepository = portalUserRepository;
        this.userRoleRepository = userRoleRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> directory() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        List<Map<String, Object>> companies = new ArrayList<Map<String, Object>>();
        for (Tenant tenant : tenantRepository.findAll()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("code", tenant.getCode());
            row.put("name", tenant.getName());
            row.put("tier", tenant.getKnowledgePlan());
            companies.add(row);
        }
        List<Map<String, Object>> permissions = new ArrayList<Map<String, Object>>();
        for (String code : PortalAccessService.PAGES) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("code", code);
            permissions.add(row);
        }
        List<Map<String, Object>> roles = new ArrayList<Map<String, Object>>();
        for (PortalRole role : roleRepository.findAll()) {
            roles.add(roleRow(role));
        }
        List<Map<String, Object>> users = new ArrayList<Map<String, Object>>();
        for (PortalUser user : portalUserRepository.findAll()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("login", user.getEmail());
            row.put("name", user.getDisplayName());
            row.put("company", user.getTenant() == null ? "" : user.getTenant().getCode());
            row.put("companyName", user.getTenant() == null ? "" : user.getTenant().getName());
            row.put("tier", user.getTenant() == null ? "REGULAR" : user.getTenant().getKnowledgePlan());
            row.put("roles", portalAccessService.roleCodes(user));
            users.add(row);
        }
        out.put("companies", companies);
        out.put("permissions", permissions);
        out.put("roles", roles);
        out.put("users", users);
        return out;
    }

    @Transactional
    public Map<String, Object> createCompany(String code, String name) {
        String slug = slug(code, "Company code");
        if (tenantRepository.findByCode(slug).isPresent()) {
            throw new IllegalArgumentException("That company already exists.");
        }
        String title = name == null ? "" : name.trim();
        if (title.isEmpty()) {
            throw new IllegalArgumentException("Company name is required.");
        }
        Tenant tenant = tenantService.createClinic(
                slug,
                title,
                "company-" + slug,
                "en",
                slug,
                "You are the WhatsApp assistant for " + title + ". Be short and kind."
        );
        portalAccessService.ensure(tenant);
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("code", tenant.getCode());
        row.put("name", tenant.getName());
        return row;
    }

    @Transactional
    public Map<String, Object> createRole(String companyCode, String code, String name) {
        Tenant tenant = company(companyCode);
        String slug = slug(code, "Role code");
        if ("owner".equals(slug) || "admin".equals(slug) || "staff".equals(slug)) {
            throw new IllegalArgumentException("That role already exists for every company.");
        }
        if (roleRepository.findByTenantIdAndCode(tenant.getId(), slug).isPresent()) {
            throw new IllegalArgumentException("That role already exists for this company.");
        }
        String title = name == null ? "" : name.trim();
        if (title.isEmpty()) {
            title = slug;
        }
        PortalRole role = new PortalRole();
        role.setTenantId(tenant.getId());
        role.setCode(slug);
        role.setName(title);
        role = roleRepository.save(role);
        return roleRow(role);
    }

    @Transactional
    public Map<String, Object> savePermissions(Long roleId, List<String> codes) {
        PortalRole role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("Role not found."));
        if ("owner".equals(role.getCode()) || "admin".equals(role.getCode())) {
            throw new IllegalArgumentException("Owner and admin keep every page.");
        }
        for (PortalRolePermission link : rolePermissionRepository.findByRoleId(role.getId())) {
            rolePermissionRepository.delete(link);
        }
        if (codes != null) {
            for (String code : codes) {
                if (code == null || !PortalAccessService.PAGES.contains(code)) {
                    continue;
                }
                PortalPermission permission = permissionRepository.findByCode(code).orElse(null);
                if (permission == null) {
                    continue;
                }
                PortalRolePermission link = new PortalRolePermission();
                link.setRoleId(role.getId());
                link.setPermissionId(permission.getId());
                rolePermissionRepository.save(link);
            }
        }
        return roleRow(role);
    }

    @Transactional
    public Map<String, Object> createUser(String login, String displayName, String password, String companyCode, String roleCode) {
        String userLogin = login == null ? "" : login.trim().toLowerCase();
        if (!userLogin.matches("[a-z][a-z0-9._-]{2,40}")) {
            throw new IllegalArgumentException("Login must start with a letter and use letters, numbers, dots, or dashes.");
        }
        if (portalUserRepository.findByEmailIgnoreCase(userLogin).isPresent()) {
            throw new IllegalArgumentException("That login already exists.");
        }
        String name = displayName == null ? "" : displayName.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Name is required.");
        }
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("Password must be at least 8 characters.");
        }
        Tenant tenant = company(companyCode);
        portalAccessService.ensure(tenant);
        String roleName = roleCode == null ? "" : roleCode.trim().toLowerCase();
        PortalRole role = roleRepository.findByTenantIdAndCode(tenant.getId(), roleName).orElse(null);
        if (role == null) {
            throw new IllegalArgumentException("Choose a role from that company.");
        }
        if ("admin".equals(role.getCode())) {
            throw new IllegalArgumentException("The admin role is not assigned from this form.");
        }
        portalAuthService.ensureAccount(tenant, userLogin, name, password);
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(userLogin)
                .orElseThrow(() -> new IllegalArgumentException("User was not saved."));
        if (!"owner".equals(role.getCode())) {
            for (PortalUserRole link : userRoleRepository.findByUserId(user.getId())) {
                userRoleRepository.delete(link);
            }
            PortalUserRole link = new PortalUserRole();
            link.setUserId(user.getId());
            link.setRoleId(role.getId());
            userRoleRepository.save(link);
        }
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("login", user.getEmail());
        row.put("name", user.getDisplayName());
        row.put("company", tenant.getCode());
        row.put("roles", portalAccessService.roleCodes(user));
        return row;
    }

    private Map<String, Object> roleRow(PortalRole role) {
        Tenant tenant = tenantRepository.findById(role.getTenantId()).orElse(null);
        List<String> pages = new ArrayList<String>();
        for (PortalRolePermission link : rolePermissionRepository.findByRoleId(role.getId())) {
            PortalPermission permission = permissionRepository.findById(link.getPermissionId()).orElse(null);
            if (permission != null) {
                pages.add(permission.getCode());
            }
        }
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", role.getId());
        row.put("code", role.getCode());
        row.put("name", role.getName());
        row.put("company", tenant == null ? "" : tenant.getCode());
        row.put("companyName", tenant == null ? "" : tenant.getName());
        row.put("locked", Boolean.valueOf("owner".equals(role.getCode()) || "admin".equals(role.getCode())));
        row.put("permissions", pages);
        return row;
    }

    private Tenant company(String code) {
        String slug = code == null ? "" : code.trim();
        Tenant tenant = tenantRepository.findByCode(slug).orElse(null);
        if (tenant == null) {
            throw new IllegalArgumentException("Choose a company.");
        }
        return tenant;
    }

    private static String slug(String raw, String label) {
        String value = raw == null ? "" : raw.trim().toLowerCase();
        if (!value.matches("[a-z][a-z0-9-]{1,40}")) {
            throw new IllegalArgumentException(label + " must start with a letter and use letters, numbers, or dashes.");
        }
        return value;
    }
}
