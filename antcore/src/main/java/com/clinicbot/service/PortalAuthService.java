package com.clinicbot.service;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.PortalUserRepository;
import com.clinicbot.repository.TenantRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class PortalAuthService {

    public static final String SAMPLE_EMAIL = "billing@demo-clinic.local";
    public static final String SAMPLE_PASSWORD = "demo-clinic";

    /** Reject company logos larger than 3MB. */
    public static final int MAX_LOGO_BYTES = 3 * 1024 * 1024;

    private final PortalUserRepository portalUserRepository;
    private final TenantRepository tenantRepository;
    private final PortalAccessService portalAccessService;
    private final PlatformSettingService platformSettingService;
    private final SubscriptionBillingService subscriptionBillingService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public PortalAuthService(PortalUserRepository portalUserRepository,
                             TenantRepository tenantRepository,
                             PortalAccessService portalAccessService,
                             PlatformSettingService platformSettingService,
                             SubscriptionBillingService subscriptionBillingService) {
        this.portalUserRepository = portalUserRepository;
        this.tenantRepository = tenantRepository;
        this.portalAccessService = portalAccessService;
        this.platformSettingService = platformSettingService;
        this.subscriptionBillingService = subscriptionBillingService;
    }

    /**
     * Creates or updates a sign-in. Owner access is granted when the user has no role yet.
     * A password already stored is left as it is.
     */
    @Transactional
    public void ensureAccount(Tenant tenant, String login, String displayName, String password) {
        if (tenant == null || login == null || login.trim().isEmpty()) {
            return;
        }
        String key = login.trim();
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(key).orElse(null);
        if (user == null) {
            user = portalUserRepository.findByUsernameIgnoreCase(key).orElse(null);
        }
        boolean created = user == null;
        if (created) {
            user = new PortalUser();
            user.setEmail(key);
            user.setPasswordHash(encoder.encode(password));
        }
        user.setTenant(tenant);
        user.setDisplayName(displayName);
        rememberUsername(user, key);
        portalUserRepository.save(user);
        portalAccessService.ensure(tenant);
    }

    /** Moves an existing sign-in to a new login. Does nothing when the new login is already taken. */
    @Transactional
    public void renameLogin(String from, String to) {
        if (from == null || to == null || to.trim().isEmpty()) {
            return;
        }
        String next = to.trim();
        String previous = from.trim();
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(previous).orElse(null);
        if (user == null) {
            user = portalUserRepository.findByUsernameIgnoreCase(previous).orElse(null);
        }
        if (user == null) {
            return;
        }
        PortalUser takenEmail = portalUserRepository.findByEmailIgnoreCase(next).orElse(null);
        if (takenEmail != null && !sameUser(takenEmail, user)) {
            return;
        }
        PortalUser takenName = portalUserRepository.findByUsernameIgnoreCase(next).orElse(null);
        if (takenName != null && !sameUser(takenName, user)) {
            return;
        }
        boolean nameWasLogin = user.getUsername() != null && user.getUsername().equalsIgnoreCase(previous);
        user.setEmail(next);
        if (nameWasLogin || user.getUsername() == null || user.getUsername().trim().isEmpty()) {
            if (next.indexOf('@') < 0) {
                user.setUsername(next);
            } else if (nameWasLogin) {
                user.setUsername(null);
            }
        }
        portalUserRepository.save(user);
    }

    @Transactional
    public void ensureAdmin(String login) {
        if (login == null) {
            return;
        }
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(login.trim()).orElse(null);
        portalAccessService.grantAdmin(user);
    }

    /** Sets one company role. Does not change the stored password or grant superuser. */
    @Transactional
    public void assignRole(String login, String roleCode) {
        if (login == null || roleCode == null) {
            return;
        }
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(login.trim()).orElse(null);
        portalAccessService.assignSingleRole(user, roleCode);
    }

    /**
     * Gives Darryl Lim and Angeline Ang the one website superuser role.
     * Raine and the demo owner are left as company owners.
     * Stored passwords are not changed.
     */
    @Transactional
    public void ensureSiteOwners() {
        Tenant website = tenantRepository.findByCode("antcore").orElse(null);
        if (website == null) {
            return;
        }
        grantSiteOwner(website, "darryllim");
        grantSiteOwner(website, "angelineang");
    }

    private void grantSiteOwner(Tenant website, String login) {
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(login).orElse(null);
        if (user == null) {
            user = portalUserRepository.findByUsernameIgnoreCase(login).orElse(null);
        }
        portalAccessService.grantSuperuser(user, website);
    }

    @Transactional
    public void ensureSampleOwner(Tenant tenant) {
        if (portalUserRepository.findByEmailIgnoreCase(SAMPLE_EMAIL).isPresent()) {
            return;
        }
        PortalUser user = new PortalUser();
        user.setTenant(tenant);
        user.setEmail(SAMPLE_EMAIL);
        user.setDisplayName("Demo owner");
        user.setPasswordHash(encoder.encode(SAMPLE_PASSWORD));
        portalUserRepository.save(user);
    }

    /**
     * Signs in with the typed email or username.
     * An exact username match wins when that text is also some account's email.
     * Matching is case-insensitive and is never a partial string.
     * A stored password is not rewritten.
     */
    @Transactional
    public Map<String, Object> login(String email, String password) {
        PortalUser user = matchLogin(email);
        if (user == null || !encoder.matches(password, user.getPasswordHash())) {
            return null;
        }
        return issueSession(user);
    }

    /** True when this exact email is an active user of an active company. Does not open a session. */
    @Transactional(readOnly = true)
    public boolean canSignInWithEmail(String email) {
        PortalUser user = userForEmail(email);
        if (user == null || !user.isActive()) {
            return false;
        }
        Tenant tenant = user.getTenant();
        return tenant != null && tenant.isActive();
    }

    /**
     * Opens the same portal session a password login would, for a Google account
     * whose email is already a workspace user. Unknown emails are not created.
     */
    @Transactional
    public Map<String, Object> issueSessionForEmail(String email) {
        return issueSession(userForEmail(email));
    }

    /**
     * Lets this existing sign-in also open with a Google address.
     * The username and password stay as they are. Unknown people are not created.
     */
    @Transactional
    public void linkGoogleEmail(String login, String googleEmail) {
        if (login == null || googleEmail == null) {
            return;
        }
        String key = login.trim();
        String google = googleEmail.trim();
        if (key.isEmpty() || google.indexOf('@') < 1) {
            return;
        }
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(key).orElse(null);
        if (user == null) {
            user = portalUserRepository.findByUsernameIgnoreCase(key).orElse(null);
        }
        if (user == null) {
            return;
        }
        PortalUser taken = portalUserRepository.findByGoogleEmailIgnoreCase(google).orElse(null);
        if (taken != null && !sameUser(taken, user)) {
            return;
        }
        PortalUser takenEmail = portalUserRepository.findByEmailIgnoreCase(google).orElse(null);
        if (takenEmail != null && !sameUser(takenEmail, user)) {
            return;
        }
        if (exactText(user.getGoogleEmail(), google)) {
            return;
        }
        user.setGoogleEmail(google);
        portalUserRepository.save(user);
    }

    private PortalUser userForEmail(String email) {
        String key = email == null ? "" : email.trim();
        if (key.isEmpty()) {
            return null;
        }
        PortalUser byEmail = portalUserRepository.findByEmailIgnoreCase(key).orElse(null);
        if (exactText(byEmail == null ? null : byEmail.getEmail(), key)) {
            return byEmail;
        }
        PortalUser byGoogle = portalUserRepository.findByGoogleEmailIgnoreCase(key).orElse(null);
        if (exactText(byGoogle == null ? null : byGoogle.getGoogleEmail(), key)) {
            return byGoogle;
        }
        return null;
    }

    @Transactional
    public Map<String, Object> issueSession(PortalUser user) {
        if (user == null) {
            return null;
        }
        Tenant tenant = user.getTenant();
        if (tenant == null || !tenant.isActive() || !user.isActive()) {
            return null;
        }
        user.setSessionToken(UUID.randomUUID().toString());
        user.setSessionSeenAt(Instant.now());
        portalUserRepository.save(user);
        portalAccessService.ensure(tenant);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("company", tenant.getCode());
        out.put("name", tenant.getName());
        out.put("email", displayEmail(user));
        out.put("username", displayUsername(user));
        out.put("contactPhone", user.getContactPhone() == null ? "" : user.getContactPhone());
        out.put("displayName", user.getDisplayName() == null ? "" : user.getDisplayName());
        out.put("token", user.getSessionToken());
        out.put("logo", sidebarLogo(tenant));
        out.put("roles", portalAccessService.roleCodes(user));
        out.put("pages", portalAccessService.pagesFor(user));
        out.put("idleMinutes", Integer.valueOf(idleMinutes(user)));
        out.put("tier", tenant.getKnowledgePlan());
        out.put("colony", tenant.getColony());
        out.put("industry", tenant.getIndustryTemplate() == null ? "" : tenant.getIndustryTemplate());
        out.put("tokenLabel", tokenLabel(tenant));
        putSubscription(tenant, out);
        return out;
    }

    /**
     * Exact username first, then exact email.
     * The repository compares the whole value, so a prefix or substring does not match.
     */
    PortalUser matchLogin(String typed) {
        String key = typed == null ? "" : typed.trim();
        if (key.isEmpty()) {
            return null;
        }
        PortalUser byUsername = portalUserRepository.findByUsernameIgnoreCase(key).orElse(null);
        if (!exactText(byUsername == null ? null : byUsername.getUsername(), key)) {
            byUsername = null;
        }
        PortalUser byEmail = portalUserRepository.findByEmailIgnoreCase(key).orElse(null);
        if (!exactText(byEmail == null ? null : byEmail.getEmail(), key)) {
            byEmail = null;
        }
        return preferLogin(byUsername, byEmail);
    }

    /** Username wins when the same text is both a username and an email. */
    public static PortalUser preferLogin(PortalUser byUsername, PortalUser byEmail) {
        if (byUsername != null) {
            return byUsername;
        }
        return byEmail;
    }

    /** Whole value only. "darryl" does not match "darryllim". Case does not matter. */
    public static boolean exactText(String stored, String typed) {
        if (stored == null || typed == null) {
            return false;
        }
        return stored.equalsIgnoreCase(typed);
    }

    /** Copies a username-shaped login onto the username column. Passwords stay as they are. */
    @Transactional
    public void backfillUsernames() {
        for (PortalUser user : portalUserRepository.findAll()) {
            String email = user.getEmail();
            rememberUsername(user, email == null ? "" : email);
        }
    }

    /** A login with no @ is the username. An email login stays on the email column. */
    private void rememberUsername(PortalUser user, String key) {
        if (user == null || key == null) {
            return;
        }
        String name = key.trim();
        if (name.isEmpty() || name.indexOf('@') >= 0) {
            return;
        }
        String current = user.getUsername();
        if (current != null && current.trim().equalsIgnoreCase(name)) {
            return;
        }
        if (current != null && !current.trim().isEmpty()) {
            return;
        }
        PortalUser taken = portalUserRepository.findByUsernameIgnoreCase(name).orElse(null);
        if (taken != null && !sameUser(taken, user)) {
            return;
        }
        user.setUsername(name);
        portalUserRepository.save(user);
    }

    private static boolean sameUser(PortalUser left, PortalUser right) {
        if (left == null || right == null) {
            return false;
        }
        if (left == right) {
            return true;
        }
        return left.getId() != null && left.getId().equals(right.getId());
    }

    /** Stored email column is the login; username column holds contact email for admin-created users. */
    public static String displayEmail(PortalUser user) {
        if (user == null) return "";
        if (isEmail(user.getUsername())) return user.getUsername().trim();
        if (isEmail(user.getEmail())) return user.getEmail().trim();
        if (isEmail(user.getGoogleEmail())) return user.getGoogleEmail().trim();
        return "";
    }
    public static String displayUsername(PortalUser user) {
        if (user == null) return "";
        if (user.getEmail() != null && !user.getEmail().trim().isEmpty() && !isEmail(user.getEmail())) return user.getEmail().trim();
        if (user.getUsername() != null && !user.getUsername().trim().isEmpty() && !isEmail(user.getUsername())) return user.getUsername().trim();
        return "";
    }
    private static boolean isEmail(String v) { return v != null && v.trim().indexOf('@') > 0; }

    @Transactional
    public Map<String, Object> updateContactPhone(String authorization, String phone) {
        if (!keepAlive(authorization)) throw new PortalForbiddenException("Sign in again.");
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user == null) throw new PortalForbiddenException("Sign in again.");
        String next = phone == null ? "" : phone.trim();
        if (!next.isEmpty() && !next.matches("^[+0-9][0-9 ()-]{6,30}$")) {
            throw new IllegalArgumentException("Enter a valid phone / WhatsApp number.");
        }
        user.setContactPhone(next.isEmpty() ? null : next);
        portalUserRepository.save(user);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("ok", Boolean.TRUE);
        out.put("contactPhone", next);
        return out;
    }


    private PortalUser requireUser(String authorization) {
        if (!keepAlive(authorization)) throw new PortalForbiddenException("Sign in again.");
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user == null) throw new PortalForbiddenException("Sign in again.");
        return user;
    }
    private static String clean(String v, int max) {
        String out = v == null ? "" : v.trim();
        if (out.length() > max) throw new IllegalArgumentException("Value is too long.");
        return out;
    }
    private static String cleanPhone(String v) {
        String out = clean(v, 32);
        if (!out.isEmpty() && !out.matches("^[+0-9][0-9 ()-]{6,30}$")) throw new IllegalArgumentException("Enter a valid phone / WhatsApp number.");
        return out;
    }
    private static String cleanEmail(String v) {
        String out = clean(v, 255);
        if (!out.isEmpty() && !out.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw new IllegalArgumentException("Enter a valid email.");
        return out;
    }
    @Transactional(readOnly = true)
    public Map<String, Object> accountSettings(String authorization) {
        PortalUser u = requireUser(authorization);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("contactPhone", u.getContactPhone() == null ? "" : u.getContactPhone());
        out.put("billingContactName", u.getBillingContactName() == null ? "" : u.getBillingContactName());
        out.put("billingContactEmail", u.getBillingContactEmail() == null ? "" : u.getBillingContactEmail());
        out.put("billingContactPhone", u.getBillingContactPhone() == null ? "" : u.getBillingContactPhone());
        out.put("notifyEmail", Boolean.valueOf(u.getNotifyEmail() == null || u.getNotifyEmail().booleanValue()));
        out.put("notifyWhatsapp", Boolean.valueOf(u.getNotifyWhatsapp() != null && u.getNotifyWhatsapp().booleanValue()));
        out.put("preferredLanguage", u.getPreferredLanguage() == null ? "" : u.getPreferredLanguage());
        out.put("preferredTimezone", u.getPreferredTimezone() == null ? "Asia/Kuala_Lumpur" : u.getPreferredTimezone());
        out.put("preferredCurrency", u.getPreferredCurrency() == null ? "MYR" : u.getPreferredCurrency());
        out.put("twoFactorEnabled", Boolean.FALSE);
        out.put("twoFactorAvailable", Boolean.FALSE);
        out.put("sessionSeenAt", u.getSessionSeenAt() == null ? "" : u.getSessionSeenAt().toString());
        return out;
    }
    @Transactional
    public Map<String, Object> updateAccountSettings(String authorization, Map<String, Object> body) {
        PortalUser u = requireUser(authorization);
        Map<String, Object> b = body == null ? new HashMap<String, Object>() : body;
        String lang = clean(str(b.get("preferredLanguage")), 8);
        if (!lang.isEmpty() && !"en".equals(lang) && !"ms".equals(lang) && !"zh".equals(lang)) throw new IllegalArgumentException("Choose English, Bahasa Malaysia, or Chinese.");
        String tz = clean(str(b.get("preferredTimezone")), 64);
        try { if (!tz.isEmpty()) java.time.ZoneId.of(tz); } catch (Exception e) { throw new IllegalArgumentException("Choose a valid timezone."); }
        String cur = clean(str(b.get("preferredCurrency")), 8).toUpperCase();
        if (!cur.isEmpty() && !"MYR".equals(cur) && !"USD".equals(cur) && !"SGD".equals(cur)) throw new IllegalArgumentException("Choose MYR, USD, or SGD.");
        u.setContactPhone(emptyToNull(cleanPhone(str(b.get("contactPhone")))));
        u.setBillingContactName(emptyToNull(clean(str(b.get("billingContactName")), 128)));
        u.setBillingContactEmail(emptyToNull(cleanEmail(str(b.get("billingContactEmail")))));
        u.setBillingContactPhone(emptyToNull(cleanPhone(str(b.get("billingContactPhone")))));
        u.setNotifyEmail(Boolean.valueOf(bool(b.get("notifyEmail"), true)));
        u.setNotifyWhatsapp(Boolean.valueOf(bool(b.get("notifyWhatsapp"), false)));
        u.setPreferredLanguage(emptyToNull(lang));
        u.setPreferredTimezone(emptyToNull(tz));
        u.setPreferredCurrency(emptyToNull(cur));
        portalUserRepository.save(u);
        return accountSettings(authorization);
    }
    private static String str(Object v) { return v == null ? "" : String.valueOf(v); }
    private static boolean bool(Object v, boolean dflt) { return v instanceof Boolean ? ((Boolean) v).booleanValue() : dflt; }
    private static String emptyToNull(String v) { return v == null || v.isEmpty() ? null : v; }

    @Transactional
    public void changePassword(String authorization, String current, String next) {
        PortalUser u = requireUser(authorization);
        if (current == null || !encoder.matches(current, u.getPasswordHash())) throw new IllegalArgumentException("Current password is wrong.");
        replacePassword(u, next);
    }

    /** Current sign-in, including the pages this user may open. */
    @Transactional
    public Map<String, Object> sessionInfo(String authorization) {
        if (!keepAlive(authorization)) {
            throw new PortalForbiddenException("Sign in again.");
        }
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user == null) {
            throw new PortalForbiddenException("Sign in again.");
        }
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("idleMinutes", Integer.valueOf(idleMinutes(user)));
        out.put("pages", portalAccessService.pagesFor(user));
        out.put("email", displayEmail(user));
        out.put("username", displayUsername(user));
        out.put("contactPhone", user.getContactPhone() == null ? "" : user.getContactPhone());
        out.put("displayName", user.getDisplayName() == null ? "" : user.getDisplayName());
        out.put("roles", portalAccessService.roleCodes(user));
        out.put("logo", sidebarLogo(user.getTenant()));
        out.put("company", user.getTenant() == null ? "" : user.getTenant().getCode());
        out.put("companyName", user.getTenant() == null || user.getTenant().getName() == null ? "" : user.getTenant().getName());
        out.put("tier", user.getTenant() == null ? "REGULAR" : user.getTenant().getKnowledgePlan());
        out.put("colony", user.getTenant() == null ? "sprout" : user.getTenant().getColony());
        out.put("industry", user.getTenant() == null || user.getTenant().getIndustryTemplate() == null ? "" : user.getTenant().getIndustryTemplate());
        out.put("tokenLabel", tokenLabel(user.getTenant()));
        putSubscription(user.getTenant(), out);
        return out;
    }

    private void putSubscription(Tenant tenant, Map<String, Object> out) {
        if (tenant != null && subscriptionBillingService != null) {
            subscriptionBillingService.expireIfDue(tenant);
        }
        String status = tenant == null || tenant.getSubscriptionStatus() == null ? "" : tenant.getSubscriptionStatus().name();
        boolean expired = tenant != null && !tenant.hasActiveSubscription();
        out.put("subscriptionStatus", status);
        out.put("subscriptionExpired", Boolean.valueOf(expired));
    }

    /** Platform or bring-your-own-key token label shown beside the signed-in company. */
    public static String tokenLabel(Tenant tenant) {
        if (tenant == null || tenant.getLlmMode() == null) {
            return "platform_tokens";
        }
        return tenant.getLlmMode().name().toLowerCase() + "_tokens";
    }

    @Transactional
    public void replacePassword(PortalUser user, String password) {
        if (user == null) {
            throw new IllegalArgumentException("User not found.");
        }
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("Password must be at least 8 characters.");
        }
        user.setPasswordHash(encoder.encode(password));
        portalUserRepository.save(user);
    }

    /**
     * Active user of an active company, plus the mailbox a reset link can use.
     * Unknown logins and accounts with no real email return null.
     */
    @Transactional(readOnly = true)
    public PasswordResetAddresses.Target matchForReset(String login) {
        PortalUser user = matchLogin(login);
        if (user == null || !user.isActive() || user.getId() == null) {
            return null;
        }
        Tenant tenant = user.getTenant();
        if (tenant == null || !tenant.isActive()) {
            return null;
        }
        String to = PasswordResetAddresses.deliverable(user.getEmail(), user.getUsername(), user.getGoogleEmail());
        if (to == null) {
            return null;
        }
        return new PasswordResetAddresses.Target(user.getId().longValue(), to);
    }

    @Transactional
    public void saveResetToken(long userId, String hash, Instant expires) {
        PortalUser user = portalUserRepository.findById(Long.valueOf(userId)).orElse(null);
        if (user == null) {
            return;
        }
        user.setPasswordResetHash(hash);
        user.setPasswordResetExpires(expires);
        portalUserRepository.save(user);
    }

    /** Replaces the password when the link is still fresh, then signs that user out. */
    @Transactional
    public void completeReset(String token, String password, String confirm) {
        if (token == null || token.trim().isEmpty()) {
            throw new IllegalArgumentException("This reset link is missing. Ask for a new one.");
        }
        if (password == null || confirm == null || !password.equals(confirm)) {
            throw new IllegalArgumentException("The two passwords do not match.");
        }
        String hash = PasswordResetAddresses.hash(token.trim());
        PortalUser user = portalUserRepository.findByPasswordResetHash(hash).orElse(null);
        if (user == null || !PasswordResetAddresses.usable(user.getPasswordResetExpires(), Instant.now())) {
            throw new IllegalArgumentException("This reset link has expired. Ask for a new one.");
        }
        replacePassword(user, password);
        user.setPasswordResetHash(null);
        user.setPasswordResetExpires(null);
        user.setSessionToken(null);
        user.setSessionSeenAt(null);
        portalUserRepository.save(user);
    }

    /**
     * Minutes with no portal use before this sign-in is cleared.
     * Uses that user's company. A user with no company keeps the 10-minute fallback.
     */
    public int idleMinutes(PortalUser user) {
        Tenant tenant = user == null ? null : user.getTenant();
        if (tenant == null) {
            return idleMinutes();
        }
        return tenant.getIdleMinutes();
    }

    /** A website superuser stays signed in. Everyone else is cleared after the company idle limit. */
    static boolean idleSignOut(boolean superuser, Instant seen, Instant now, int limitMinutes) {
        if (superuser || limitMinutes <= 0 || seen == null || now == null) {
            return false;
        }
        return now.isAfter(seen.plus(limitMinutes, ChronoUnit.MINUTES));
    }

    /** Platform fallback when a sign-in has no company. Never shorter than 5 minutes. */
    public int idleMinutes() {
        return platformSettingService.idleMinutes();
    }

    @Transactional
    public PortalUser requireOwner(String authorization) {
        if (!keepAlive(authorization)) {
            throw new PortalForbiddenException("Sign in again.");
        }
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user == null || !portalAccessService.roleCodes(user).contains("owner")) {
            throw new PortalForbiddenException("Only the company owner can change the photo.");
        }
        return user;
    }

    @Transactional
    public PortalUser requireAdmin(String authorization) {
        if (!keepAlive(authorization)) {
            throw new PortalForbiddenException("Sign in again.");
        }
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user == null || !portalAccessService.canManageUsers(user)) {
            if (user != null && PortalAccessService.staffCannotManageUsers(portalAccessService.roleCodes(user))) {
                throw new PortalForbiddenException("Staff cannot create or delete users.");
            }
            throw new PortalForbiddenException("Only an owner or admin can manage users.");
        }
        return user;
    }

    /** User Config deletes always require the signed-in actor to re-type their password. */
    public void requireConfirmPassword(PortalUser actor, String password) {
        if (password == null || password.trim().isEmpty()) {
            throw new IllegalArgumentException("Password is required to delete.");
        }
        if (actor == null || actor.getPasswordHash() == null || !encoder.matches(password, actor.getPasswordHash())) {
            throw new PortalForbiddenException("Password is wrong.");
        }
    }

    /**
     * Owner or admin of the signed-in company may see a masked model key and change it.
     * Staff may use the engine list, but not the key.
     */
    @Transactional(readOnly = true)
    /** Signed-in user's email/username for audit logs. Empty when unknown. */
    public String actorLabel(String authorization) {
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user == null) {
            return "";
        }
        if (user.getEmail() != null && !user.getEmail().trim().isEmpty()) {
            return user.getEmail().trim();
        }
        if (user.getUsername() != null && !user.getUsername().trim().isEmpty()) {
            return user.getUsername().trim();
        }
        return user.getId() == null ? "" : "user:" + user.getId();
    }

    public boolean canEditModelKeys(String authorization) {
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        return user != null && portalAccessService.canManageUsers(user);
    }

    /** Signed-in company, and only when this user is an owner or admin of it. */
    @Transactional
    public Tenant requireModelKeyEditor(String authorization, String tenantCode) {
        Tenant tenant = requireTenant(authorization, tenantCode);
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user != null && portalAccessService.canManageUsers(user)) {
            return tenant;
        }
        if (user != null && PortalAccessService.staffCannotManageUsers(portalAccessService.roleCodes(user))) {
            throw new PortalForbiddenException("Staff cannot view or edit model keys.");
        }
        throw new PortalForbiddenException("Only an owner or admin can manage model keys.");
    }

    /** Owner or admin of this company may connect its business accounts. Staff may not. */
    @Transactional
    public Tenant requireChannelEditor(String authorization, String tenantCode) {
        Tenant tenant = requireTenant(authorization, tenantCode);
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user != null && portalAccessService.canManageUsers(user)) {
            return tenant;
        }
        if (user != null && PortalAccessService.staffCannotManageUsers(portalAccessService.roleCodes(user))) {
            throw new PortalForbiddenException("Staff cannot connect a business account.");
        }
        throw new PortalForbiddenException("Only an owner or admin can connect a business account.");
    }

    /** Human Marketplace is company-admin only: owner/admin of this company (or platform superuser). Staff may not see it. */
    @Transactional
    public Tenant requireMarketplaceAdmin(String authorization, String tenantCode) {
        Tenant tenant = requireTenant(authorization, tenantCode);
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user != null && portalAccessService.canManageUsers(user)) {
            return tenant;
        }
        throw new PortalForbiddenException("Only a company admin or owner can access the Human Marketplace.");
    }

    /** Owner or admin of this company only (e.g. permanent contact deletion). Staff may not. */
    @Transactional
    public Tenant requireCompanyAdmin(String authorization, String tenantCode) {
        Tenant tenant = requireTenant(authorization, tenantCode);
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user != null && portalAccessService.canManageUsers(user)) {
            return tenant;
        }
        throw new PortalForbiddenException("Only a company owner or admin can delete a contact.");
    }

    /**
     * Owner or admin of this company may confirm and send WhatsApp
     * broadcasts (money leaves the account per message). Staff may build
     * drafts and view results, but cannot send or schedule.
     */
    @Transactional
    public Tenant requireCampaignSender(String authorization, String tenantCode) {
        Tenant tenant = requireTenant(authorization, tenantCode);
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user != null && portalAccessService.canManageUsers(user)) {
            return tenant;
        }
        throw new PortalForbiddenException(
                "Only an owner or admin can confirm and send a WhatsApp campaign. "
                        + "Staff can save it as a draft for the owner to confirm.");
    }

    /** Clears the sign-in. A missing token is already signed out. */
    @Transactional
    public void logout(String authorization) {
        String token = bearerToken(authorization);
        if (token.isEmpty()) {
            return;
        }
        PortalUser user = portalUserRepository.findBySessionToken(token).orElse(null);
        if (user == null) {
            return;
        }
        user.setSessionToken(null);
        user.setSessionSeenAt(null);
        portalUserRepository.save(user);
    }

    /**
     * Accepts a live sign-in and records this use.
     * An idle sign-in is cleared and rejected. A website superuser is never cleared for idle time.
     */
    @Transactional
    public boolean keepAlive(String authorization) {
        String token = bearerToken(authorization);
        if (token.isEmpty()) {
            return false;
        }
        PortalUser user = portalUserRepository.findBySessionToken(token).orElse(null);
        Tenant tenant = user == null ? null : user.getTenant();
        if (user != null && !user.isActive()) {
            user.setSessionToken(null);
            user.setSessionSeenAt(null);
            portalUserRepository.save(user);
            return false;
        }
        if (user == null || tenant == null || !tenant.isActive()) {
            return false;
        }
        int limit = idleMinutes(user);
        Instant seen = user.getSessionSeenAt();
        Instant now = Instant.now();
        if (idleSignOut(portalAccessService.isSuperuser(user), seen, now, limit)) {
            user.setSessionToken(null);
            user.setSessionSeenAt(null);
            portalUserRepository.save(user);
            return false;
        }
        if (limit > 0) {
            user.setSessionSeenAt(now);
            portalUserRepository.save(user);
        }
        return true;
    }

    /** Puts the AntCore wordmark on the platform company once. An uploaded logo is left as it is. */
    @Transactional
    public void ensureAntcoreLogo(Tenant tenant) {
        if (tenant == null || (tenant.getLogoBase64() != null && !tenant.getLogoBase64().isEmpty())) {
            return;
        }
        InputStream in = PortalAuthService.class.getResourceAsStream("/antcore-logo.png");
        if (in == null) {
            return;
        }
        try {
            byte[] bytes = readAll(in);
            if (bytes.length == 0 || bytes.length > 2 * 1024 * 1024 || imageMime(bytes) == null) {
                return;
            }
            tenant.setLogoMime("image/png");
            tenant.setLogoBase64(Base64.getEncoder().encodeToString(bytes));
            tenantRepository.save(tenant);
        } catch (IOException ignored) {
            return;
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                return;
            }
        }
    }

    /** Puts the Nuvo mark on demo-clinic once. A logo the company uploaded is left as it is. */
    @Transactional
    public void ensureNuvoLogo(Tenant tenant) {
        if (tenant == null || (tenant.getLogoBase64() != null && !tenant.getLogoBase64().isEmpty())) {
            return;
        }
        InputStream in = PortalAuthService.class.getResourceAsStream("/nuvo-logo.png");
        if (in == null) {
            return;
        }
        try {
            byte[] bytes = readAll(in);
            if (bytes.length == 0 || bytes.length > MAX_LOGO_BYTES || imageMime(bytes) == null) {
                return;
            }
            tenant.setLogoMime("image/png");
            tenant.setLogoBase64(Base64.getEncoder().encodeToString(bytes));
            tenantRepository.save(tenant);
        } catch (IOException ignored) {
            return;
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                return;
            }
        }
    }

    /**
     * Stores one photo on the company. Every user of that company sees it.
     * Only an owner or admin of that same company may change it.
     */
    @Transactional
    public String saveLogo(String authorization, byte[] bytes, String companyCode) {
        if (!keepAlive(authorization)) {
            throw new PortalForbiddenException("Sign in again.");
        }
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        if (user == null || !PortalAccessService.roleCanManageUsers(portalAccessService.roleCodes(user))) {
            throw new PortalForbiddenException("Only an owner or admin can change the company photo.");
        }
        Tenant own = user.getTenant();
        String requested = companyCode == null ? "" : companyCode.trim();
        if (own == null || (!requested.isEmpty() && !requested.equals(own.getCode()))) {
            throw new PortalForbiddenException("Only an owner or admin can change the company photo.");
        }
        Tenant tenant = own;
        checkLogo(bytes);
        tenant.setLogoMime(imageMime(bytes));
        tenant.setLogoBase64(Base64.getEncoder().encodeToString(bytes));
        tenantRepository.save(tenant);
        return logoPath(tenant);
    }

    /** The stored company logo, or null when this company has none. */
    @Transactional(readOnly = true)
    public LogoFile readLogo(String companyCode) {
        if (companyCode == null || companyCode.trim().isEmpty()) {
            return null;
        }
        Tenant tenant = tenantRepository.findByCode(companyCode.trim()).orElse(null);
        if (tenant == null || tenant.getLogoBase64() == null || tenant.getLogoBase64().isEmpty()
                || tenant.getLogoMime() == null || tenant.getLogoMime().isEmpty()) {
            return null;
        }
        try {
            return new LogoFile(Base64.getDecoder().decode(tenant.getLogoBase64()), tenant.getLogoMime());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** Bytes and type of a company logo already stored for the sidebar. */
    public static final class LogoFile {
        private final byte[] bytes;
        private final String mime;

        public LogoFile(byte[] bytes, String mime) {
            this.bytes = bytes;
            this.mime = mime;
        }

        public byte[] getBytes() { return bytes; }
        public String getMime() { return mime; }
    }

    static void checkLogo(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("Choose a logo image.");
        }
        if (bytes.length > MAX_LOGO_BYTES) {
            throw new IllegalArgumentException("Logo must be 3MB or smaller.");
        }
        if (imageMime(bytes) == null) {
            throw new IllegalArgumentException("Use a PNG, JPG, WEBP, or GIF logo.");
        }
    }

    /**
     * The company on this sign-in.
     * Staff, admin, and owner of that company share it.
     */
    @Transactional
    public Tenant requireSession(String authorization) {
        if (!keepAlive(authorization)) {
            throw new PortalForbiddenException("Sign in again to open this company.");
        }
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        Tenant tenant = user == null ? null : user.getTenant();
        if (tenant == null || !tenant.isActive()) {
            throw new PortalForbiddenException("Sign in again to open this company.");
        }
        return tenant;
    }

    /**
     * Workspace reads and writes belong to the company that signed in.
     * A website superuser may open another company.
     * Anyone else who asks for a different company is rejected.
     */
    @Transactional
    public Tenant requireTenant(String authorization, String tenantCode) {
        if (!keepAlive(authorization)) {
            throw new PortalForbiddenException("Sign in again to open this company.");
        }
        PortalUser user = portalUserRepository.findBySessionToken(bearerToken(authorization)).orElse(null);
        Tenant home = user == null ? null : user.getTenant();
        if (user == null || !user.isActive() || home == null || !home.isActive()) {
            throw new PortalForbiddenException("Sign in again to open this company.");
        }
        String requested = tenantCode == null ? "" : tenantCode.trim();
        boolean same = home.getCode() != null && home.getCode().equals(requested);
        if (!PortalAccessService.canReachCompany(portalAccessService.isSuperuser(user), same)) {
            throw new PortalForbiddenException("This belongs to another company.");
        }
        if (same) {
            return home;
        }
        Tenant other = tenantRepository.findByCode(requested).orElse(null);
        if (other == null || !other.isActive() || other.isRemoved()) {
            throw new PortalForbiddenException("This belongs to another company.");
        }
        return other;
    }

    static String logoPath(Tenant tenant) {
        if (tenant == null || tenant.getCode() == null || tenant.getCode().isEmpty()
                || tenant.getLogoBase64() == null || tenant.getLogoBase64().isEmpty()
                || tenant.getLogoMime() == null || tenant.getLogoMime().isEmpty()) {
            return "";
        }
        return "/api/auth/logo/" + tenant.getCode();
    }

    /**
     * Path for the bottom-left sidebar slot.
     * Antcore keeps that slot blank while the only stored image is the bundled wordmark.
     * A logo they choose is stored on the tenant and returned here.
     */
    static String sidebarLogo(Tenant tenant) {
        if (isBundledAntcoreMark(tenant)) {
            return "";
        }
        return logoPath(tenant);
    }

    /** True when this Antcore row still has the bundled wordmark, not a logo someone chose. */
    static boolean isBundledAntcoreMark(Tenant tenant) {
        if (tenant == null || tenant.getCode() == null || !"antcore".equals(tenant.getCode().trim().toLowerCase())) {
            return false;
        }
        if (tenant.getLogoBase64() == null || tenant.getLogoBase64().isEmpty()) {
            return false;
        }
        byte[] bundled = bundledBytes("/antcore-logo.png");
        if (bundled == null || bundled.length == 0) {
            return false;
        }
        try {
            return Arrays.equals(Base64.getDecoder().decode(tenant.getLogoBase64()), bundled);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static byte[] bundledBytes(String path) {
        InputStream in = PortalAuthService.class.getResourceAsStream(path);
        if (in == null) {
            return null;
        }
        try {
            return readAll(in);
        } catch (IOException ex) {
            return null;
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                /* the bytes are already read */
            }
        }
    }

    static String logoDataUrl(Tenant tenant) {
        if (tenant == null || tenant.getLogoBase64() == null || tenant.getLogoBase64().isEmpty()
                || tenant.getLogoMime() == null || tenant.getLogoMime().isEmpty()) {
            return "";
        }
        return "data:" + tenant.getLogoMime() + ";base64," + tenant.getLogoBase64();
    }

    static String imageMime(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "image/png";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (bytes.length >= 6 && bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F') {
            return "image/gif";
        }
        if (bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /** Live session user for telemetry, or null when unsigned. Does not throw. */
    @Transactional(readOnly = true)
    public PortalUser findSessionUser(String authorization) {
        String token = bearerToken(authorization);
        if (token.isEmpty()) {
            return null;
        }
        return portalUserRepository.findBySessionToken(token).orElse(null);
    }

    static String bearerToken(String authorization) {
        if (authorization == null) {
            return "";
        }
        String value = authorization.trim();
        if (value.length() > 7 && value.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return value.substring(7).trim();
        }
        return "";
    }
}
