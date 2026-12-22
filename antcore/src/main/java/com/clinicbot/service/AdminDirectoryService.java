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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Companies, roles, permissions, and sign-ins for an admin. */
@Service
public class AdminDirectoryService {

    /** Shown when a role already has users in its company, so the name cannot change. */
    public static final String ROLE_HAS_USERS = "This role has users assigned, so it cannot be edited.";

    /** The Antcore superuser permission (role code superuser, name Superuser) cannot be deleted. */
    public static final String SUPERUSER_PERMISSION_KEPT = "The Antcore superuser permission cannot be deleted.";

    /** Only a superuser may delete anything in User Configuration. */
    public static final String SUPERUSER_DELETE_ONLY = "Only a superuser can delete in User Configuration.";

    private static final Logger log = LoggerFactory.getLogger(AdminDirectoryService.class);

    private final TenantRepository tenantRepository;
    private final TenantService tenantService;
    private final PortalAuthService portalAuthService;
    private final PortalAccessService portalAccessService;
    private final PortalRoleRepository roleRepository;
    private final PortalPermissionRepository permissionRepository;
    private final PortalRolePermissionRepository rolePermissionRepository;
    private final PortalUserRepository portalUserRepository;
    private final PortalUserRoleRepository userRoleRepository;
    private final SubscriptionBillingService subscriptionBillingService;
    private final TelemetryService telemetryService;

    public AdminDirectoryService(TenantRepository tenantRepository,
                                 TenantService tenantService,
                                 PortalAuthService portalAuthService,
                                 PortalAccessService portalAccessService,
                                 PortalRoleRepository roleRepository,
                                 PortalPermissionRepository permissionRepository,
                                 PortalRolePermissionRepository rolePermissionRepository,
                                 PortalUserRepository portalUserRepository,
                                 PortalUserRoleRepository userRoleRepository,
                                 SubscriptionBillingService subscriptionBillingService,
                                 TelemetryService telemetryService) {
        this.tenantRepository = tenantRepository;
        this.tenantService = tenantService;
        this.portalAuthService = portalAuthService;
        this.portalAccessService = portalAccessService;
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.portalUserRepository = portalUserRepository;
        this.userRoleRepository = userRoleRepository;
        this.subscriptionBillingService = subscriptionBillingService;
        this.telemetryService = telemetryService;
    }

    @Transactional
    public Map<String, Object> directory(PortalUser actor) {
        requireManager(actor);
        boolean allCompanies = platform(actor);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        List<Tenant> visible = new ArrayList<Tenant>();
        List<Map<String, Object>> companies = new ArrayList<Map<String, Object>>();
        for (Tenant tenant : tenantRepository.findAll()) {
            if (tenant.isRemoved()) {
                continue;
            }
            if (!allCompanies && !sameCompany(actor, tenant)) {
                continue;
            }
            portalAccessService.ensure(tenant);
            visible.add(tenant);
            companies.add(companyRow(tenant));
        }
        Map<Long, int[]> ownerTallies = new HashMap<Long, int[]>();
        for (Tenant tenant : visible) {
            ownerTallies.put(tenant.getId(), ownerTally(tenant));
        }
        List<Map<String, Object>> permissions = new ArrayList<Map<String, Object>>();
        for (String code : PortalAccessService.PAGES) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("code", code);
            permissions.add(row);
        }
        List<Map<String, Object>> roles = new ArrayList<Map<String, Object>>();
        for (PortalRole role : roleRepository.findAll()) {
            Tenant tenant = tenantRepository.findById(role.getTenantId()).orElse(null);
            if (tenant == null || tenant.isRemoved()) {
                continue;
            }
            if (!allCompanies && !sameCompany(actor, tenant)) {
                continue;
            }
            if (PortalAccessService.isSuperuserCode(role.getCode()) && !allCompanies) {
                continue;
            }
            roles.add(roleRow(role));
        }
        List<Map<String, Object>> users = new ArrayList<Map<String, Object>>();
        for (PortalUser user : portalUserRepository.findAll()) {
            if (user.getTenant() != null && user.getTenant().isRemoved()) {
                continue;
            }
            if (!allCompanies && !sameCompany(actor, user.getTenant())) {
                continue;
            }
            List<String> codes = portalAccessService.roleCodes(user);
            int totalOwners = 0;
            int activeOwners = 0;
            if (user.getTenant() != null && ownerTallies.containsKey(user.getTenant().getId())) {
                int[] tally = ownerTallies.get(user.getTenant().getId());
                totalOwners = tally[0];
                activeOwners = tally[1];
            }
            boolean holdsOwner = codes.contains("owner");
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("login", user.getEmail());
            row.put("email", user.getUsername() == null ? "" : user.getUsername());
            row.put("name", user.getDisplayName());
            row.put("company", user.getTenant() == null ? "" : user.getTenant().getCode());
            row.put("companyName", user.getTenant() == null ? "" : user.getTenant().getName());
            row.put("tier", user.getTenant() == null ? "REGULAR" : user.getTenant().getKnowledgePlan());
            row.put("roles", codes);
            row.put("role", PortalAccessService.primaryAccountRole(codes));
            row.put("active", Boolean.valueOf(user.isActive()));
            row.put("lastOwner", Boolean.valueOf(holdsOwner && ((user.isActive() && activeOwners <= 1) || totalOwners <= 1)));
            users.add(row);
        }
        out.put("companies", companies);
        out.put("permissions", permissions);
        out.put("roles", roles);
        out.put("users", users);
        out.put("superuser", Boolean.valueOf(allCompanies));
        return out;
    }

    @Transactional
    public Map<String, Object> createCompany(String code, String name, String industry, PortalUser actor) {
        requirePlatform(actor);
        String slug = slug(code, "Company code");
        String title = name == null ? "" : name.trim();
        if (title.isEmpty()) {
            throw new IllegalArgumentException("Company name is required.");
        }
        String category = requireIndustry(industry);
        Tenant existing = tenantRepository.findByCode(slug).orElse(null);
        if (existing != null && existing.isActive() && !existing.isRemoved()) {
            throw new IllegalArgumentException("That company already exists.");
        }
        if (existing != null) {
            existing.setActive(true);
            existing.setRemoved(false);
            existing.setName(title);
            existing.setIndustryTemplate(category);
            Tenant tenant = tenantService.save(existing);
            portalAccessService.ensure(tenant);
            return companyRow(tenant);
        }
        Tenant tenant = tenantService.createClinic(
                slug,
                title,
                "company-" + slug,
                "en",
                slug,
                "You are the WhatsApp assistant for " + title + ". Be short and kind."
        );
        tenant.setIndustryTemplate(category);
        tenant = tenantService.save(tenant);
        portalAccessService.ensure(tenant);
        return companyRow(tenant);
    }

    /**
     * One company and only that company's users.
     * A superuser may open any company. An owner or admin may open only their own.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> companyDetail(String code, PortalUser actor) {
        requireManager(actor);
        Tenant tenant = companyAny(code);
        if (!PortalAccessService.canReachCompany(platform(actor), sameCompany(actor, tenant))) {
            throw new PortalForbiddenException("You can only manage users of your own company.");
        }
        Map<String, Object> row = companyRow(tenant);
        row.put("users", usersOf(tenant));
        return row;
    }

    /**
     * Saves the company record.
     * Name and industry stay with a superuser.
     * Chat timeout and login kick-out are saved on this company by a superuser, or by that company's owner or admin.
     */
    @Transactional
    public Map<String, Object> updateCompany(String code, String name, String industry, Integer chatMinutes, Integer idleMinutes, PortalUser actor) {
        requireManager(actor);
        Tenant tenant = companyAny(code);
        if (name != null && name.trim().isEmpty()) {
            throw new IllegalArgumentException("Company name is required.");
        }
        boolean nameChanged = name != null && !name.trim().equals(tenant.getName() == null ? "" : tenant.getName());
        boolean industryChanged = industry != null && !industry.trim().isEmpty()
                && !industry.trim().equalsIgnoreCase(tenant.getIndustryTemplate());
        if (nameChanged || industryChanged) {
            requirePlatform(actor);
            if (nameChanged) {
                tenant.setName(name.trim());
            }
            if (industryChanged) {
                tenant.setIndustryTemplate(requireIndustry(industry));
            }
        }
        if (chatMinutes != null || idleMinutes != null) {
            if (!PortalAccessService.canEditCompanyTimeouts(platform(actor), sameCompany(actor, tenant), portalAccessService.roleCodes(actor))) {
                throw new PortalForbiddenException("Only that company's owner or admin can change these times.");
            }
            if (chatMinutes != null) {
                tenant.setChatSessionMinutes(chatMinutes.intValue());
            }
            if (idleMinutes != null) {
                tenant.setIdleMinutes(idleMinutes.intValue());
            }
        }
        return companyRow(tenantService.save(tenant));
    }

    /**
     * Turns a company on or off.
     * Turning it off also turns off every user of that company, except darryllim and angelineang.
     * Turning it on leaves those users as they are.
     */
    @Transactional
    public Map<String, Object> setCompanyActive(String code, boolean active, PortalUser actor) {
        requirePlatform(actor);
        Tenant tenant = companyAny(code);
        if (!active && signedInCompany(actor, tenant)) {
            throw new IllegalArgumentException("You cannot deactivate the company you are signed in to.");
        }
        tenant.setActive(active);
        tenant.setRemoved(false);
        Tenant saved = tenantService.save(tenant);
        if (!active) {
            deactivateUsersInCompany(saved);
        }
        return companyRow(saved);
    }

    /**
     * Same save as deactivating one user: inactive, and the current sign-in is cleared.
     * Only users whose company is this one. Website owners stay active.
     * Callers must not use this when the company is being turned back on.
     */
    private void deactivateUsersInCompany(Tenant tenant) {
        if (tenant == null || tenant.getId() == null) {
            return;
        }
        Long companyId = tenant.getId();
        for (PortalUser user : portalUserRepository.findByTenant_Id(companyId)) {
            if (!includedInCompanyDeactivation(user, companyId)) {
                continue;
            }
            user.setActive(false);
            user.setSessionToken(null);
            user.setSessionSeenAt(null);
            portalUserRepository.save(user);
        }
    }

    /** Owner, admin, and staff of this company. Not darryllim or angelineang, and not another company. */
    static boolean includedInCompanyDeactivation(PortalUser user, Long companyId) {
        if (user == null || companyId == null || user.getTenant() == null || user.getTenant().getId() == null) {
            return false;
        }
        if (!companyId.equals(user.getTenant().getId())) {
            return false;
        }
        return !siteOwner(user);
    }

    @Transactional
    public Map<String, Object> deleteCompany(String code, PortalUser actor) {
        requireSuperuserDelete(actor, "company", code);
        Tenant tenant = companyAny(code);
        if (signedInCompany(actor, tenant)) {
            throw new IllegalArgumentException("You cannot delete the company you are signed in to.");
        }
        tenant.setActive(false);
        tenant.setRemoved(true);
        tenantService.save(tenant);
        auditDelete(actor, "company", tenant.getCode(), "deleted", 200);
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("code", tenant.getCode());
        row.put("deleted", Boolean.TRUE);
        return row;
    }

    @Transactional
    public Map<String, Object> createRole(String companyCode, String code, String name, PortalUser actor) {
        Tenant tenant = company(companyCode);
        requireCompany(actor, tenant);
        String slug = slug(code, "Role code");
        if (PortalAccessService.isSuperuserCode(slug)) {
            throw new PortalForbiddenException("A company cannot create a superuser.");
        }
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
        if (PortalAccessService.isSuperuserCode(title)) {
            throw new PortalForbiddenException("A company cannot create a superuser.");
        }
        PortalRole role = new PortalRole();
        role.setTenantId(tenant.getId());
        role.setCode(slug);
        role.setName(title);
        role = roleRepository.save(role);
        return roleRow(role);
    }

    @Transactional
    public Map<String, Object> updateRole(Long roleId, String name, PortalUser actor) {
        PortalRole role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("Role not found."));
        rejectSuperuserChange(role);
        requireCompany(actor, tenantOf(role));
        if (roleHasAssignedUsers(assignedUsersInCompany(role))) {
            throw new IllegalArgumentException(ROLE_HAS_USERS);
        }
        String title = name == null ? "" : name.trim();
        if (title.isEmpty()) {
            throw new IllegalArgumentException("Role name is required.");
        }
        if (PortalAccessService.isSuperuserCode(title)) {
            throw new PortalForbiddenException("A company cannot create a superuser.");
        }
        role.setName(title);
        return roleRow(roleRepository.save(role));
    }

    @Transactional
    public Map<String, Object> setRoleActive(Long roleId, boolean active, PortalUser actor) {
        PortalRole role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("Role not found."));
        rejectSuperuserChange(role);
        requireCompany(actor, tenantOf(role));
        role.setActive(active);
        return roleRow(roleRepository.save(role));
    }

    @Transactional
    public Map<String, Object> setPermissionsActive(Long roleId, boolean active, PortalUser actor) {
        PortalRole role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("Role not found."));
        rejectSuperuserChange(role);
        requireCompany(actor, tenantOf(role));
        role.setPermissionsActive(active);
        return roleRow(roleRepository.save(role));
    }

    @Transactional
    public Map<String, Object> deleteRole(Long roleId, PortalUser actor) {
        requireSuperuserDelete(actor, "role", String.valueOf(roleId));
        PortalRole role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("Role not found."));
        if (protectedSuperuserPermission(role.getCode())) {
            throw new PortalForbiddenException(SUPERUSER_PERMISSION_KEPT);
        }
        rejectSuperuserChange(role);
        requireCompany(actor, tenantOf(role));
        if ("owner".equals(role.getCode()) || "admin".equals(role.getCode()) || "staff".equals(role.getCode())) {
            throw new IllegalArgumentException("Owner, staff, and admin stay on the company.");
        }
        for (PortalRolePermission link : rolePermissionRepository.findByRoleId(role.getId())) {
            rolePermissionRepository.delete(link);
        }
        for (PortalUserRole link : userRoleRepository.findByRoleId(role.getId())) {
            userRoleRepository.delete(link);
        }
        roleRepository.delete(role);
        auditDelete(actor, "role", String.valueOf(roleId), "deleted", 200);
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", roleId);
        row.put("deleted", Boolean.TRUE);
        return row;
    }

    /**
     * Removes one permission from the Permission tab.
     * The Antcore superuser permission is refused.
     * Every other permission is removed, including owner, admin, and staff.
     * Users who held it lose that role link only. Their accounts stay, and they stay active.
     * An owner or admin can do this only in their own company. Staff cannot.
     */
    @Transactional
    public Map<String, Object> deletePermission(Long roleId, PortalUser actor) {
        requireSuperuserDelete(actor, "permission", String.valueOf(roleId));
        PortalRole role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("Role not found."));
        if (protectedSuperuserPermission(role.getCode())) {
            throw new PortalForbiddenException(SUPERUSER_PERMISSION_KEPT);
        }
        requireCompany(actor, tenantOf(role));
        for (PortalRolePermission link : rolePermissionRepository.findByRoleId(role.getId())) {
            rolePermissionRepository.delete(link);
        }
        for (PortalUserRole link : userRoleRepository.findByRoleId(role.getId())) {
            userRoleRepository.delete(link);
        }
        auditDelete(actor, "permission", String.valueOf(roleId), "deleted", 200);
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", roleId);
        row.put("deleted", Boolean.TRUE);
        return row;
    }

    @Transactional
    public Map<String, Object> savePermissions(Long roleId, List<String> codes, PortalUser actor) {
        PortalRole role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("Role not found."));
        if (protectedSuperuserPermission(role.getCode()) && (codes == null || codes.isEmpty())) {
            throw new PortalForbiddenException(SUPERUSER_PERMISSION_KEPT);
        }
        rejectSuperuserChange(role);
        requireCompany(actor, tenantOf(role));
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
    public Map<String, Object> createUser(String login, String email, String displayName, String password, String companyCode, String roleCode, PortalUser actor) {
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
        if (PortalAccessService.isSiteOwnerLogin(userLogin)) {
            throw new PortalForbiddenException("The website owners stay superusers.");
        }
        Tenant tenant = company(companyCode);
        requireCompany(actor, tenant);
        portalAccessService.ensure(tenant);
        PortalRole role = accountRole(tenant, roleCode);
        portalAuthService.ensureAccount(tenant, userLogin, name, password);
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(userLogin)
                .orElseThrow(() -> new IllegalArgumentException("User was not saved."));
        String emailVal = email == null ? "" : email.trim();
        if (!emailVal.isEmpty()) {
            user.setUsername(emailVal);
            portalUserRepository.save(user);
        }
        portalAccessService.assignSingleRole(user, role);
        return userRow(user, tenant);
    }

    @Transactional
    public Map<String, Object> updateUser(String login, String email, String displayName, String password, String companyCode, String roleCode, PortalUser actor) {
        String userLogin = login == null ? "" : login.trim();
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(userLogin).orElse(null);
        if (user == null) {
            throw new IllegalArgumentException("User not found.");
        }
        requireCompany(actor, user.getTenant());
        protectSiteOwner(actor, user);
        String name = displayName == null ? "" : displayName.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Name is required.");
        }
        Tenant tenant = company(companyCode);
        requireCompany(actor, tenant);
        if (siteOwner(user) && user.getTenant() != null && tenant != null && !user.getTenant().getId().equals(tenant.getId())) {
            throw new PortalForbiddenException("The website owners stay superusers.");
        }
        portalAccessService.ensure(tenant);
        PortalRole role = accountRole(tenant, roleCode);
        keepLastOwner(user, tenant, role.getCode());
        user.setDisplayName(name);
        user.setTenant(tenant);
        if (email != null) {
            user.setUsername(email.trim().isEmpty() ? null : email.trim());
        }
        portalUserRepository.save(user);
        if (password != null && !password.isEmpty()) {
            portalAuthService.replacePassword(user, password);
        }
        portalAccessService.assignSingleRole(user, role);
        return userRow(user, tenant);
    }

    @Transactional
    public Map<String, Object> setUserActive(String login, boolean active, PortalUser actor) {
        String userLogin = login == null ? "" : login.trim();
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(userLogin).orElse(null);
        if (user == null) {
            throw new IllegalArgumentException("User not found.");
        }
        requireCompany(actor, user.getTenant());
        if (!active && sameLogin(actor, user)) {
            throw new IllegalArgumentException("You cannot deactivate the signed-in user.");
        }
        if (!active) {
            keepSiteOwner(user);
            keepLastOwner(user, null, null);
            user.setSessionToken(null);
            user.setSessionSeenAt(null);
        }
        user.setActive(active);
        portalUserRepository.save(user);
        return userRow(user, user.getTenant());
    }

    @Transactional
    public Map<String, Object> deleteUser(String login, PortalUser actor) {
        requireSuperuserDelete(actor, "user", login == null ? "" : login.trim());
        String userLogin = login == null ? "" : login.trim();
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(userLogin).orElse(null);
        if (user == null) {
            throw new IllegalArgumentException("User not found.");
        }
        requireCompany(actor, user.getTenant());
        if (PortalAccessService.refusesUserDelete(platform(actor), siteOwner(user), sameLogin(actor, user), losesLastOwner(user))) {
            if (sameLogin(actor, user)) {
                throw new IllegalArgumentException("You cannot delete the signed-in user.");
            }
            if (siteOwner(user)) {
                throw new PortalForbiddenException("The website owners stay superusers.");
            }
            throw new IllegalArgumentException("A company must keep at least one owner.");
        }
        for (PortalUserRole link : userRoleRepository.findByUserId(user.getId())) {
            userRoleRepository.delete(link);
        }
        portalUserRepository.delete(user);
        auditDelete(actor, "user", userLogin, "deleted", 200);
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("login", userLogin);
        row.put("deleted", Boolean.TRUE);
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
        boolean owner = "owner".equals(role.getCode());
        boolean admin = "admin".equals(role.getCode());
        boolean staff = "staff".equals(role.getCode());
        boolean superuser = PortalAccessService.isSuperuserCode(role.getCode());
        row.put("locked", Boolean.valueOf(owner || admin || superuser));
        row.put("builtin", Boolean.valueOf(owner || admin || staff || superuser));
        row.put("active", Boolean.valueOf(role.isActive()));
        row.put("permissionsActive", Boolean.valueOf(role.isPermissionsActive()));
        row.put("permissions", pages);
        row.put("userCount", Integer.valueOf(assignedUsersInCompany(role)));
        return row;
    }

    /** Users in this role's company who hold the role. Another company's users do not count. */
    private int assignedUsersInCompany(PortalRole role) {
        if (role == null || role.getId() == null) {
            return 0;
        }
        List<Long> companies = new ArrayList<Long>();
        for (PortalUserRole link : userRoleRepository.findByRoleId(role.getId())) {
            if (link == null || link.getUserId() == null) {
                continue;
            }
            PortalUser member = portalUserRepository.findById(link.getUserId()).orElse(null);
            Long companyId = null;
            if (member != null && member.getTenant() != null) {
                companyId = member.getTenant().getId();
            }
            companies.add(companyId);
        }
        return usersHoldingRoleInCompany(role.getTenantId(), companies);
    }

    /** A role can be renamed only while nobody in its company holds it. */
    public static boolean roleHasAssignedUsers(int usersInSameCompany) {
        return usersInSameCompany > 0;
    }

    /**
     * How many assigned users belong to the role's company.
     * A superuser still counts only that company. An owner or admin only sees their own company's roles.
     */
    public static int usersHoldingRoleInCompany(Long roleCompanyId, List<Long> assigneeCompanyIds) {
        if (roleCompanyId == null || assigneeCompanyIds == null) {
            return 0;
        }
        int count = 0;
        for (Long companyId : assigneeCompanyIds) {
            if (roleCompanyId.equals(companyId)) {
                count++;
            }
        }
        return count;
    }

    private Map<String, Object> companyRow(Tenant tenant) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("code", tenant.getCode());
        row.put("name", tenant.getName());
        row.put("tier", tenant.getKnowledgePlan());
        row.put("colony", tenant.getColony());
        row.put("industry", tenant.getIndustryTemplate());
        row.put("industryName", IndustryCatalog.name(tenant.getIndustryTemplate()));
        if (subscriptionBillingService != null) {
            subscriptionBillingService.expireIfDue(tenant);
        }
        row.put("active", Boolean.valueOf(tenant.isActive()));
        row.put("subscriptionStatus", tenant.getSubscriptionStatus() == null ? "" : tenant.getSubscriptionStatus().name());
        row.put("logo", PortalAuthService.logoPath(tenant));
        row.put("chatSessionMinutes", Integer.valueOf(tenant.getChatSessionMinutes()));
        row.put("idleMinutes", Integer.valueOf(tenant.getIdleMinutes()));
        return row;
    }

    /** Users whose tenant id is this company. Another company's rows are left out. */
    private List<Map<String, Object>> usersOf(Tenant tenant) {
        List<Map<String, Object>> users = new ArrayList<Map<String, Object>>();
        if (tenant == null || tenant.getId() == null) {
            return users;
        }
        int[] tally = ownerTally(tenant);
        String code = tenant.getCode() == null ? "" : tenant.getCode();
        for (PortalUser user : portalUserRepository.findByTenant_Id(tenant.getId())) {
            if (user == null || user.getTenant() == null || !tenant.getId().equals(user.getTenant().getId())) {
                continue;
            }
            List<String> codes = portalAccessService.roleCodes(user);
            boolean holdsOwner = codes.contains("owner");
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("login", user.getEmail());
            row.put("email", user.getUsername() == null ? "" : user.getUsername());
            row.put("name", user.getDisplayName());
            row.put("company", code);
            row.put("companyName", tenant.getName() == null ? "" : tenant.getName());
            row.put("roles", codes);
            row.put("role", PortalAccessService.primaryAccountRole(codes));
            row.put("active", Boolean.valueOf(user.isActive()));
            row.put("subscriptionStatus", tenant.getSubscriptionStatus() == null ? "" : tenant.getSubscriptionStatus().name());
            row.put("lastOwner", Boolean.valueOf(holdsOwner && ((user.isActive() && tally[1] <= 1) || tally[0] <= 1)));
            users.add(row);
        }
        return users;
    }

    private Map<String, Object> userRow(PortalUser user, Tenant tenant) {
        List<String> codes = portalAccessService.roleCodes(user);
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("login", user.getEmail());
        row.put("email", user.getUsername() == null ? "" : user.getUsername());
        row.put("name", user.getDisplayName());
        row.put("company", tenant == null ? "" : tenant.getCode());
        row.put("roles", codes);
        row.put("role", PortalAccessService.primaryAccountRole(codes));
        if (tenant != null && subscriptionBillingService != null) {
            subscriptionBillingService.expireIfDue(tenant);
        }
        row.put("active", Boolean.valueOf(user.isActive()));
        row.put("subscriptionStatus", tenant == null || tenant.getSubscriptionStatus() == null ? "" : tenant.getSubscriptionStatus().name());
        return row;
    }

    private PortalRole accountRole(Tenant tenant, String roleCode) {
        String roleName = roleCode == null ? "" : roleCode.trim().toLowerCase();
        if (PortalAccessService.isSuperuserCode(roleName)) {
            throw new PortalForbiddenException("A company cannot create a superuser.");
        }
        PortalRole role = roleRepository.findByTenantIdAndCode(tenant.getId(), roleName).orElse(null);
        if (role == null) {
            throw new IllegalArgumentException("Choose a role from that company.");
        }
        return role;
    }

    /** A company admin cannot edit the website owners. The two superusers can. */
    private void protectSiteOwner(PortalUser actor, PortalUser target) {
        if (!siteOwner(target) || portalAccessService.isSuperuser(actor)) {
            return;
        }
        throw new PortalForbiddenException("The website owners stay superusers.");
    }

    /** Nobody can delete or deactivate Darryl or Angeline. */
    private void keepSiteOwner(PortalUser user) {
        if (siteOwner(user)) {
            throw new PortalForbiddenException("The website owners stay superusers.");
        }
    }

    private static boolean siteOwner(PortalUser user) {
        return user != null && (PortalAccessService.isSiteOwnerLogin(user.getEmail())
                || PortalAccessService.isSiteOwnerLogin(user.getUsername()));
    }

    /** Delete would remove this company's only owner. A superuser is allowed to do that. */
    private boolean losesLastOwner(PortalUser user) {
        if (user == null || user.getTenant() == null) {
            return false;
        }
        boolean holdsOwner = portalAccessService.roleCodes(user).contains("owner");
        int[] tally = ownerTally(user.getTenant());
        return PortalAccessService.blocksOwnerLoss(holdsOwner, user.isActive(), false, tally[1], tally[0]);
    }

    private void keepLastOwner(PortalUser user, Tenant nextTenant, String nextRole) {
        if (user == null || user.getTenant() == null) {
            return;
        }
        boolean holdsOwner = portalAccessService.roleCodes(user).contains("owner");
        boolean stays = nextTenant != null
                && user.getTenant().getId().equals(nextTenant.getId())
                && "owner".equals(nextRole);
        int[] tally = ownerTally(user.getTenant());
        if (PortalAccessService.blocksOwnerLoss(holdsOwner, user.isActive(), stays, tally[1], tally[0])) {
            throw new IllegalArgumentException("A company must keep at least one owner.");
        }
    }

    /** [0] is every owner record, [1] is owners who can still sign in. */
    private int[] ownerTally(Tenant tenant) {
        int[] tally = new int[] {0, 0};
        if (tenant == null) {
            return tally;
        }
        PortalRole owner = roleRepository.findByTenantIdAndCode(tenant.getId(), "owner").orElse(null);
        if (owner == null) {
            return tally;
        }
        for (PortalUserRole link : userRoleRepository.findByRoleId(owner.getId())) {
            PortalUser member = portalUserRepository.findById(link.getUserId()).orElse(null);
            if (member != null && member.getTenant() != null && tenant.getId().equals(member.getTenant().getId())) {
                tally[0]++;
                if (member.isActive()) {
                    tally[1]++;
                }
            }
        }
        return tally;
    }

    private Tenant tenantOf(PortalRole role) {
        if (role == null) {
            throw new IllegalArgumentException("Role not found.");
        }
        Tenant tenant = tenantRepository.findById(role.getTenantId()).orElse(null);
        if (tenant == null || tenant.isRemoved()) {
            throw new IllegalArgumentException("Choose a company.");
        }
        return tenant;
    }

    private static boolean signedInCompany(PortalUser actor, Tenant tenant) {
        return actor != null && actor.getTenant() != null && tenant != null
                && tenant.getCode().equals(actor.getTenant().getCode());
    }

    private static boolean sameLogin(PortalUser actor, PortalUser user) {
        return actor != null && user != null && actor.getEmail() != null
                && actor.getEmail().equalsIgnoreCase(user.getEmail());
    }

    private void requireManager(PortalUser actor) {
        if (actor == null || actor.getTenant() == null) {
            throw new PortalForbiddenException("Sign in again.");
        }
        if (!portalAccessService.canManageUsers(actor)) {
            if (PortalAccessService.staffCannotManageUsers(portalAccessService.roleCodes(actor))) {
                throw new PortalForbiddenException("Staff cannot create or delete users.");
            }
            throw new PortalForbiddenException("Only an owner or admin can manage users.");
        }
    }

    /** The two website owners can manage every company. Every other owner or admin stays on their own company. */
    private boolean platform(PortalUser actor) {
        return portalAccessService.isSuperuser(actor);
    }

    /** True only for the existing Antcore superuser permission. */
    public static boolean protectedSuperuserPermission(String roleCode) {
        return PortalAccessService.isSuperuserCode(roleCode);
    }

    /** Role codes on the Permission tab that a delete may remove. Superuser is left out. */
    public static List<String> permissionCodesToDelete(List<String> roleCodes) {
        List<String> out = new ArrayList<String>();
        if (roleCodes == null) {
            return out;
        }
        for (String code : roleCodes) {
            if (!protectedSuperuserPermission(code)) {
                out.add(code);
            }
        }
        return out;
    }

    /**
     * When the selection is only the Antcore superuser permission, nothing is deleted.
     * A mix is not refused here: the other codes are deleted and this one is kept.
     */
    public static String permissionDeleteRefusal(List<String> roleCodes) {
        if (roleCodes == null || roleCodes.isEmpty()) {
            return null;
        }
        if (!permissionCodesToDelete(roleCodes).isEmpty()) {
            return null;
        }
        for (String code : roleCodes) {
            if (protectedSuperuserPermission(code)) {
                return SUPERUSER_PERMISSION_KEPT;
            }
        }
        return null;
    }

    /** Deleting a permission clears the role link. It does not delete or deactivate the user. */
    public static boolean permissionDeleteClearsRoleLink(boolean userAssigned) {
        return userAssigned;
    }

    public static boolean permissionDeleteRemovesUser() {
        return false;
    }

    public static boolean permissionDeleteDeactivatesUser() {
        return false;
    }

    private void rejectSuperuserChange(PortalRole role) {
        if (role != null && PortalAccessService.isSuperuserCode(role.getCode())) {
            throw new PortalForbiddenException("A company cannot create a superuser.");
        }
    }

    private boolean sameCompany(PortalUser actor, Tenant tenant) {
        return actor != null && actor.getTenant() != null && tenant != null
                && actor.getTenant().getId().equals(tenant.getId());
    }

    private void requireCompany(PortalUser actor, Tenant target) {
        requireManager(actor);
        if (target == null) {
            throw new IllegalArgumentException("Choose a company.");
        }
        if (PortalAccessService.canReachCompany(platform(actor), sameCompany(actor, target))) {
            return;
        }
        throw new PortalForbiddenException("You can only manage users of your own company.");
    }

    /** True only when the actor may delete in User Configuration (superuser). */
    public static boolean superuserDeleteAllowed(boolean superuser) {
        return superuser;
    }

    /**
     * Every User Configuration delete (company, role, permission, user) is
     * superuser-only. Company owner/admin may create, edit and deactivate,
     * never delete. Denied attempts are audited before the 403 is thrown.
     */
    private void requireSuperuserDelete(PortalUser actor, String targetType, String targetId) {
        if (superuserDeleteAllowed(platform(actor))) {
            return;
        }
        auditDelete(actor, targetType, targetId, "denied_not_superuser", 403);
        throw new PortalForbiddenException(SUPERUSER_DELETE_ONLY);
    }

    private void auditDelete(PortalUser actor, String targetType, String targetId, String outcome, int status) {
        String actorLogin = actor == null || actor.getEmail() == null ? "unknown" : actor.getEmail();
        String detail = "user_config.delete actor=" + actorLogin
                + " targetType=" + targetType + " targetId=" + targetId + " outcome=" + outcome;
        if (status >= 400) {
            log.warn(detail);
        } else {
            log.info(detail);
        }
        try {
            Long tenantId = actor != null && actor.getTenant() != null ? actor.getTenant().getId() : null;
            String tenantCode = actor != null && actor.getTenant() != null ? actor.getTenant().getCode() : null;
            telemetryService.recordEvent(TelemetryService.MODULE_ADMIN, "user_config.delete",
                    targetType + ":" + targetId, detail, tenantId, tenantCode, status);
        } catch (RuntimeException ex) {
            log.warn("user_config.delete audit telemetry failed: {}", ex.getMessage());
        }
    }

    private void requirePlatform(PortalUser actor) {
        requireManager(actor);
        if (!platform(actor)) {
            throw new PortalForbiddenException("You can only manage users of your own company.");
        }
    }

    private Tenant company(String code) {
        Tenant tenant = companyAny(code);
        if (!tenant.isActive()) {
            throw new IllegalArgumentException("Choose a company.");
        }
        return tenant;
    }

    private Tenant companyAny(String code) {
        String slug = code == null ? "" : code.trim();
        Tenant tenant = tenantRepository.findByCode(slug).orElse(null);
        if (tenant == null || tenant.isRemoved()) {
            throw new IllegalArgumentException("Choose a company.");
        }
        return tenant;
    }

    private static String requireIndustry(String industry) {
        String category = industry == null ? "" : industry.trim().toLowerCase();
        if (!IndustryCatalog.known(category)) {
            throw new IllegalArgumentException("Choose an industry.");
        }
        return category;
    }

    private static String slug(String raw, String label) {
        String value = raw == null ? "" : raw.trim().toLowerCase();
        if (!value.matches("[a-z][a-z0-9-]{1,40}")) {
            throw new IllegalArgumentException(label + " must start with a letter and use letters, numbers, or dashes.");
        }
        return value;
    }
}
