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
 * Owner and admin can manage users and roles for their own company.
 * Superuser is one role, and only the two website owners hold it. They can open every company.
 * Staff is created with every page once. Removing a staff page stays removed.
 * Staff can use the workspace and cannot manage users or roles.
 * A company cannot create another superuser.
 * A row in portal_user_permission allows or blocks one page for one user and wins over roles.
 */
@Service
public class PortalAccessService {

    public static final String SUPERUSER = "superuser";

    /** Display name of the one Antcore superuser permission. Not a second role. */
    public static final String SUPERUSER_NAME = "Superuser";

    public static final List<String> PAGES = Arrays.asList(
            "dashboard",
            "mobile",
            "onboarding",
            "engine",
            "funnel",
            "social",
            "child",
            "crm",
            "intake",
            "knowledge",
            "promoSchedule",
            "campaigns",
            "calendar",
            "catalog",
            "branches",
            "market",
            "analytics",
            "payments",
            "wallet",
            "waba",
            "widget",
            "integrations",
            "support",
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
        ensurePermissions();
        PortalRole owner = ensureRole(tenant, "owner", "Owner", true);
        ensureRole(tenant, "staff", "Staff", false);
        ensureRole(tenant, "admin", "Admin", true);
        if (!assignOwnerToUserWithNoRole()) {
            return;
        }
        for (PortalUser user : portalUserRepository.findByTenant_Id(tenant.getId())) {
            if (userRoleRepository.findByUserId(user.getId()).isEmpty()) {
                grantRole(user.getId(), owner.getId());
            }
        }
    }

    /**
     * Deleting a permission clears that role link and leaves the account as it is.
     * A user with no role is not turned into an owner and is not deactivated.
     */
    static boolean assignOwnerToUserWithNoRole() {
        return false;
    }

    /**
     * A person with no role does not receive every company page.
     * Clearing their role link must not open the rest of the product.
     */
    static boolean grantEveryPageWhenNoRole() {
        return false;
    }

    /**
     * Owner and admin pick up a new page only while they still have pages.
     * A permission delete that clears every page stays cleared.
     * A role created now still starts with its pages.
     */
    static boolean restoreMissingPages(boolean created, boolean grantAll, int existingPageCount) {
        if (created) {
            return true;
        }
        return grantAll && existingPageCount > 0;
    }

    /**
     * Company workspace pages for this person.
     * A website superuser only receives User configuration. Every other page belongs to one company.
     */
    @Transactional(readOnly = true)
    public List<String> pagesFor(PortalUser user) {
        if (isSuperuser(user)) {
            List<String> only = new ArrayList<String>();
            only.add("users");
            return only;
        }
        Set<String> pages = new LinkedHashSet<String>();
        List<PortalUserRole> roles = userRoleRepository.findByUserId(user.getId());
        for (PortalUserRole link : roles) {
            PortalRole role = roleRepository.findById(link.getRoleId()).orElse(null);
            if (role == null || !role.isActive() || !role.isPermissionsActive() || isSuperuserCode(role.getCode())) {
                continue;
            }
            for (PortalRolePermission grant : rolePermissionRepository.findByRoleId(link.getRoleId())) {
                PortalPermission permission = permissionRepository.findById(grant.getPermissionId()).orElse(null);
                if (permission != null && PAGES.contains(permission.getCode())) {
                    pages.add(permission.getCode());
                }
            }
        }
        if (roles.isEmpty() && grantEveryPageWhenNoRole()) {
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

    /** Owner and admin may manage their own company. The two website owners may manage every company. Staff may not. */
    @Transactional(readOnly = true)
    public boolean canManageUsers(PortalUser user) {
        if (user == null) {
            return false;
        }
        List<String> codes = roleCodes(user);
        return managesUsers(codes, user.getEmail(), user.getUsername());
    }

    /** True only when this person is Darryl or Angeline and holds the superuser role. */
    @Transactional(readOnly = true)
    public boolean isSuperuser(PortalUser user) {
        if (user == null) {
            return false;
        }
        return superuserAccess(roleCodes(user), user.getEmail(), user.getUsername());
    }

    /**
     * Adds the website superuser role without removing this person's company role.
     * Refuses every login except the two website owners, and only on the Antcore company.
     */
    @Transactional
    public void grantSuperuser(PortalUser user, Tenant website) {
        if (user == null || user.getId() == null || website == null) {
            return;
        }
        if (!isSiteOwnerLogin(user.getEmail()) && !isSiteOwnerLogin(user.getUsername())) {
            return;
        }
        if (website.getCode() == null || !"antcore".equals(website.getCode().trim().toLowerCase())) {
            return;
        }
        ensure(website);
        PortalRole role = ensureRole(website, SUPERUSER, SUPERUSER_NAME, true);
        grantRole(user.getId(), role.getId());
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
        if (isSuperuserCode(roleCode)) {
            return;
        }
        ensure(user.getTenant());
        PortalRole role = roleRepository.findByTenantIdAndCode(user.getTenant().getId(), roleCode.trim().toLowerCase()).orElse(null);
        if (role == null) {
            return;
        }
        assignSingleRole(user, role);
    }

    /**
     * Replaces every company role on this user with one role.
     * A website owner's superuser role is kept, so a company edit cannot take it away.
     */
    @Transactional
    public void assignSingleRole(PortalUser user, PortalRole role) {
        if (user == null || role == null || user.getId() == null) {
            return;
        }
        List<PortalUserRole> links = new ArrayList<PortalUserRole>(userRoleRepository.findByUserId(user.getId()));
        Long keptSuperuser = keptSuperuserRoleId(user, links);
        if (links.size() == 1 && role.getId().equals(links.get(0).getRoleId())) {
            restoreSuperuser(user.getId(), role.getId(), keptSuperuser);
            return;
        }
        for (PortalUserRole link : links) {
            userRoleRepository.delete(link);
        }
        if (!links.isEmpty()) {
            userRoleRepository.flush();
        }
        grantRole(user.getId(), role.getId());
        restoreSuperuser(user.getId(), role.getId(), keptSuperuser);
    }

    static boolean managesUsers(List<String> roleCodes, String email, String username) {
        return roleCanManageUsers(roleCodes) || superuserAccess(roleCodes, email, username);
    }

    /** Darryl Lim and Angeline Ang are the only website owners. */
    static boolean isSiteOwnerLogin(String login) {
        if (login == null) {
            return false;
        }
        String key = login.trim().toLowerCase();
        return "darryllim".equals(key) || "angelineang".equals(key);
    }

    static boolean isSuperuserCode(String code) {
        return code != null && SUPERUSER.equals(code.trim().toLowerCase());
    }

    /** Superuser reaches every company. Everyone else stays on their own company. */
    static boolean canReachCompany(boolean superuser, boolean sameCompany) {
        return superuser || sameCompany;
    }

    static boolean superuserAccess(List<String> roleCodes, String email, String username) {
        if (roleCodes == null || (!isSiteOwnerLogin(email) && !isSiteOwnerLogin(username))) {
            return false;
        }
        for (String code : roleCodes) {
            if (isSuperuserCode(code)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Chat timeout and login kick-out live on the company.
     * A superuser edits any company. That company's owner or admin edits only their own. Staff cannot.
     */
    static boolean canEditCompanyTimeouts(boolean superuser, boolean sameCompany, List<String> roleCodes) {
        if (superuser) {
            return true;
        }
        return sameCompany && roleCanManageUsers(roleCodes);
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
        if (codes.contains(SUPERUSER)) {
            return SUPERUSER;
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

    /**
     * A superuser may delete every other user, including an owner of another company,
     * even when that person is the company's only owner.
     * Nobody may delete the two website owners or the signed-in user.
     * A company owner or admin may not delete their company's last owner.
     */
    static boolean refusesUserDelete(boolean superuser, boolean websiteOwner, boolean signedInUser, boolean lastOwner) {
        if (websiteOwner || signedInUser) {
            return true;
        }
        if (superuser) {
            return false;
        }
        return lastOwner;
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

    /** @param grantAll when the role still has pages, attach any missing page. A cleared set stays cleared. */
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
        int existingPages = rolePermissionRepository.findByRoleId(role.getId()).size();
        if (restoreMissingPages(created, grantAll, existingPages)) {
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

    private Long keptSuperuserRoleId(PortalUser user, List<PortalUserRole> links) {
        if (user == null || links == null) {
            return null;
        }
        if (!isSiteOwnerLogin(user.getEmail()) && !isSiteOwnerLogin(user.getUsername())) {
            return null;
        }
        for (PortalUserRole link : links) {
            PortalRole existing = roleRepository.findById(link.getRoleId()).orElse(null);
            if (existing != null && isSuperuserCode(existing.getCode())) {
                return existing.getId();
            }
        }
        return null;
    }

    private void restoreSuperuser(Long userId, Long assignedRoleId, Long superuserRoleId) {
        if (superuserRoleId == null || superuserRoleId.equals(assignedRoleId)) {
            return;
        }
        grantRole(userId, superuserRoleId);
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
