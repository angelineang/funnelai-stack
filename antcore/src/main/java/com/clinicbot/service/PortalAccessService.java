package com.clinicbot.service;

import com.clinicbot.domain.PortalPermission;
import com.clinicbot.domain.PortalRole;
import com.clinicbot.domain.PortalRolePermission;
import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.PortalUserPermission;
import com.clinicbot.domain.PortalUserRole;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.PortalPermissionRepository;
import com.clinicbot.repository.PortalRolePermissionRepository;
import com.clinicbot.repository.PortalRoleRepository;
import com.clinicbot.repository.PortalUserPermissionRepository;
import com.clinicbot.repository.PortalUserRepository;
import com.clinicbot.repository.PortalUserRoleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Page access for the portal.
 * Owner and admin are granted every page, including pages added later, and can manage users.
 * Staff is created with every page once. Removing a staff page stays removed.
 * Staff can use the workspace and cannot manage users.
 * A row in portal_user_permission allows or blocks one page for one user and wins over roles.
 */
@Service
public class PortalAccessService {

    public static final List<String> PAGES = Arrays.asList(
            "dashboard",
            "engine",
            "funnel",
            "social",
            "child",
            "crm",
            "intake",
            "knowledge",
            "promoSchedule",
            "market",
            "analytics",
            "billing"
    );

    private final PortalPermissionRepository permissionRepository;
    private final PortalRoleRepository roleRepository;
    private final PortalRolePermissionRepository rolePermissionRepository;
    private final PortalUserRoleRepository userRoleRepository;
    private final PortalUserPermissionRepository userPermissionRepository;
    private final PortalUserRepository portalUserRepository;

    public PortalAccessService(PortalPermissionRepository permissionRepository,
                               PortalRoleRepository roleRepository,
                               PortalRolePermissionRepository rolePermissionRepository,
                               PortalUserRoleRepository userRoleRepository,
                               PortalUserPermissionRepository userPermissionRepository,
                               PortalUserRepository portalUserRepository) {
        this.permissionRepository = permissionRepository;
        this.roleRepository = roleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.userRoleRepository = userRoleRepository;
        this.userPermissionRepository = userPermissionRepository;
        this.portalUserRepository = portalUserRepository;
    }

    @Transactional
    public void ensure(Tenant tenant) {
        Map<String, PortalPermission> permissions = ensurePermissions();
        PortalRole owner = ensureRole(tenant, "owner", "Owner", true);
        ensureRole(tenant, "staff", "Staff", false);
        ensureRole(tenant, "admin", "Admin", true);
        for (PortalUser user : portalUserRepository.findByTenant_Id(tenant.getId())) {
            if (userRoleRepository.findByUserId(user.getId()).isEmpty()) {
                grantRole(user.getId(), owner.getId());
            }
        }
    }

    @Transactional(readOnly = true)
    public List<String> pagesFor(PortalUser user) {
        Set<String> pages = new LinkedHashSet<String>();
        List<PortalUserRole> roles = userRoleRepository.findByUserId(user.getId());
        for (PortalUserRole link : roles) {
            PortalRole role = roleRepository.findById(link.getRoleId()).orElse(null);
            if (role == null || !role.isActive() || !role.isPermissionsActive()) {
                continue;
            }
            for (PortalRolePermission grant : rolePermissionRepository.findByRoleId(link.getRoleId())) {
                PortalPermission permission = permissionRepository.findById(grant.getPermissionId()).orElse(null);
                if (permission != null && PAGES.contains(permission.getCode())) {
                    pages.add(permission.getCode());
                }
            }
        }
        if (roles.isEmpty()) {
            pages.addAll(PAGES);
        }
        for (PortalUserPermission override : userPermissionRepository.findByUserId(user.getId())) {
            PortalPermission permission = permissionRepository.findById(override.getPermissionId()).orElse(null);
            if (permission == null || !PAGES.contains(permission.getCode())) {
                continue;
            }
            if (override.isAllowed()) {
                pages.add(permission.getCode());
            } else {
                pages.remove(permission.getCode());
            }
        }
        List<String> ordered = new ArrayList<String>();
        for (String code : PAGES) {
            if (pages.contains(code)) {
                ordered.add(code);
            }
        }
        if (canManageUsers(user)) {
            ordered.add("users");
        }
        return ordered;
    }

    /** Owner and admin may create and delete users. Staff may not. */
    @Transactional(readOnly = true)
    public boolean canManageUsers(PortalUser user) {
        return user != null && roleCanManageUsers(roleCodes(user));
    }

    @Transactional(readOnly = true)
    public boolean isAdmin(PortalUser user) {
        if (user == null) {
            return false;
        }
        for (String code : roleCodes(user)) {
            if ("admin".equals(code)) {
                return true;
            }
        }
        return false;
    }

    /** Gives this user the admin role as well as any role they already hold. */
    @Transactional
    public void grantAdmin(PortalUser user) {
        if (user == null || user.getTenant() == null) {
            return;
        }
        ensure(user.getTenant());
        PortalRole admin = ensureRole(user.getTenant(), "admin", "Admin", true);
        grantRole(user.getId(), admin.getId());
    }

    @Transactional(readOnly = true)
    public List<String> roleCodes(PortalUser user) {
        List<String> codes = new ArrayList<String>();
        for (PortalUserRole link : userRoleRepository.findByUserId(user.getId())) {
            PortalRole role = roleRepository.findById(link.getRoleId()).orElse(null);
            if (role != null) {
                codes.add(role.getCode());
            }
        }
        return codes;
    }

    /** One account role for this user. Does not change the password. */
    @Transactional
    public void assignSingleRole(PortalUser user, String roleCode) {
        if (user == null || user.getTenant() == null || roleCode == null || roleCode.trim().isEmpty()) {
            return;
        }
        ensure(user.getTenant());
        PortalRole role = roleRepository.findByTenantIdAndCode(user.getTenant().getId(), roleCode.trim().toLowerCase()).orElse(null);
        if (role == null) {
            return;
        }
        assignSingleRole(user, role);
    }

    /** Replaces every role on this user with one company role. */
    @Transactional
    public void assignSingleRole(PortalUser user, PortalRole role) {
        if (user == null || role == null || user.getId() == null) {
            return;
        }
        List<PortalUserRole> links = new ArrayList<PortalUserRole>(userRoleRepository.findByUserId(user.getId()));
        if (links.size() == 1 && role.getId().equals(links.get(0).getRoleId())) {
            return;
        }
        for (PortalUserRole link : links) {
            userRoleRepository.delete(link);
        }
        if (!links.isEmpty()) {
            userRoleRepository.flush();
        }
        grantRole(user.getId(), role.getId());
    }

    static boolean roleCanManageUsers(List<String> roleCodes) {
        if (roleCodes == null) {
            return false;
        }
        for (String code : roleCodes) {
            if ("owner".equals(code) || "admin".equals(code)) {
                return true;
            }
        }
        return false;
    }

    static boolean staffCannotManageUsers(List<String> roleCodes) {
        if (roleCodes == null) {
            return false;
        }
        boolean staff = false;
        for (String code : roleCodes) {
            if ("staff".equals(code)) {
                staff = true;
            }
        }
        return staff && !roleCanManageUsers(roleCodes);
    }

    /** The account role shown in user config when a person still has more than one. */
    static String primaryAccountRole(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return "";
        }
        if (codes.contains("owner")) {
            return "owner";
        }
        if (codes.contains("admin")) {
            return "admin";
        }
        if (codes.contains("staff")) {
            return "staff";
        }
        return codes.get(0);
    }

    /**
     * True when this change would leave the company with no owner who can sign in,
     * or would delete the only owner record.
     */
    static boolean blocksOwnerLoss(boolean holdsOwner, boolean userActive, boolean staysOwner, int activeOwners, int totalOwners) {
        if (!holdsOwner || staysOwner) {
            return false;
        }
        if (!userActive) {
            return totalOwners <= 1;
        }
        return activeOwners <= 1;
    }

    /** True when this change would leave the company with no owner. */
    static boolean dropsLastOwner(boolean holdsOwner, String nextRole, boolean sameCompany, int owners) {
        if (!holdsOwner || owners > 1) {
            return false;
        }
        if (!sameCompany) {
            return true;
        }
        return nextRole == null || !"owner".equals(nextRole);
    }

    private Map<String, PortalPermission> ensurePermissions() {
        Map<String, PortalPermission> byCode = new LinkedHashMap<String, PortalPermission>();
        for (String code : PAGES) {
            PortalPermission permission = permissionRepository.findByCode(code).orElse(null);
            if (permission == null) {
                permission = new PortalPermission();
                permission.setCode(code);
                permission = permissionRepository.save(permission);
            }
            byCode.put(code, permission);
        }
        return byCode;
    }

    /** @param grantAll when the role already exists, still attach any missing page */
    private PortalRole ensureRole(Tenant tenant, String code, String name, boolean grantAll) {
        PortalRole role = roleRepository.findByTenantIdAndCode(tenant.getId(), code).orElse(null);
        boolean created = role == null;
        if (created) {
            role = new PortalRole();
            role.setTenantId(tenant.getId());
            role.setCode(code);
            role.setName(name);
            role = roleRepository.save(role);
        }
        if (created || grantAll) {
            for (String page : PAGES) {
                PortalPermission permission = permissionRepository.findByCode(page).orElse(null);
                if (permission == null) {
                    continue;
                }
                if (!rolePermissionRepository.findByRoleIdAndPermissionId(role.getId(), permission.getId()).isPresent()) {
                    PortalRolePermission link = new PortalRolePermission();
                    link.setRoleId(role.getId());
                    link.setPermissionId(permission.getId());
                    rolePermissionRepository.save(link);
                }
            }
        }
        return role;
    }

    private void grantRole(Long userId, Long roleId) {
        if (userRoleRepository.findByUserIdAndRoleId(userId, roleId).isPresent()) {
            return;
        }
        PortalUserRole link = new PortalUserRole();
        link.setUserId(userId);
        link.setRoleId(roleId);
        userRoleRepository.save(link);
    }
}
