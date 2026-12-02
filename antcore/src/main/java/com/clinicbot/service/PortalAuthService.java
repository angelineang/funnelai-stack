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
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class PortalAuthService {

    public static final String SAMPLE_EMAIL = "billing@demo-clinic.local";
    public static final String SAMPLE_PASSWORD = "demo-clinic";

    private static final int MAX_LOGO_BYTES = 512 * 1024;

    private final PortalUserRepository portalUserRepository;
    private final TenantRepository tenantRepository;
    private final PortalAccessService portalAccessService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public PortalAuthService(PortalUserRepository portalUserRepository,
                             TenantRepository tenantRepository,
                             PortalAccessService portalAccessService) {
        this.portalUserRepository = portalUserRepository;
        this.tenantRepository = tenantRepository;
        this.portalAccessService = portalAccessService;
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

    @Transactional
    public Map<String, Object> login(String email, String password) {
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(email).orElse(null);
        if (user == null || !encoder.matches(password, user.getPasswordHash())) {
            return null;
        }
        Tenant tenant = user.getTenant();
        if (tenant == null || !tenant.isActive()) {
            return null;
        }
        user.setSessionToken(UUID.randomUUID().toString());
        portalUserRepository.save(user);
        portalAccessService.ensure(tenant);
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("company", tenant.getCode());
        out.put("name", tenant.getName());
        out.put("email", user.getEmail());
        out.put("token", user.getSessionToken());
        out.put("logo", logoDataUrl(tenant));
        out.put("roles", portalAccessService.roleCodes(user));
        out.put("pages", portalAccessService.pagesFor(user));
        return out;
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

    @Transactional
    public String saveLogo(String authorization, byte[] bytes) {
        Tenant tenant = requireSession(authorization);
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("Choose a logo image.");
        }
        if (bytes.length > MAX_LOGO_BYTES) {
            throw new IllegalArgumentException("Logo must be 512 KB or smaller.");
        }
        String mime = imageMime(bytes);
        if (mime == null) {
            throw new IllegalArgumentException("Use a PNG, JPG, WEBP, or GIF logo.");
        }
        tenant.setLogoMime(mime);
        tenant.setLogoBase64(Base64.getEncoder().encodeToString(bytes));
        tenantRepository.save(tenant);
        return logoDataUrl(tenant);
    }

    /** The company attached to this sign-in. */
    @Transactional(readOnly = true)
    public Tenant requireSession(String authorization) {
        String token = bearerToken(authorization);
        if (token.isEmpty()) {
            throw new PortalForbiddenException("Sign in again to open this company's knowledge.");
        }
        PortalUser user = portalUserRepository.findBySessionToken(token).orElse(null);
        Tenant tenant = user == null ? null : user.getTenant();
        if (tenant == null || !tenant.isActive()) {
            throw new PortalForbiddenException("Sign in again to open this company's knowledge.");
        }
        return tenant;
    }

    /**
     * Knowledge reads and writes must belong to the company that signed in.
     * A different company code in the request is rejected.
     */
    @Transactional(readOnly = true)
    public Tenant requireTenant(String authorization, String tenantCode) {
        Tenant tenant = requireSession(authorization);
        if (tenantCode == null || !tenant.getCode().equals(tenantCode.trim())) {
            throw new PortalForbiddenException("This knowledge belongs to another company.");
        }
        return tenant;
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
