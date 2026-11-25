package com.clinicbot.service;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.PortalUserRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

@Service
public class PortalAuthService {

    public static final String SAMPLE_EMAIL = "billing@demo-clinic.local";
    public static final String SAMPLE_PASSWORD = "demo-clinic";

    private final PortalUserRepository portalUserRepository;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public PortalAuthService(PortalUserRepository portalUserRepository) {
        this.portalUserRepository = portalUserRepository;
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

    @Transactional(readOnly = true)
    public Map<String, Object> login(String email, String password) {
        PortalUser user = portalUserRepository.findByEmailIgnoreCase(email).orElse(null);
        if (user == null || !encoder.matches(password, user.getPasswordHash())) {
            return null;
        }
        Tenant tenant = user.getTenant();
        if (tenant == null || !tenant.isActive()) {
            return null;
        }
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("company", tenant.getCode());
        out.put("name", tenant.getName());
        out.put("email", user.getEmail());
        return out;
    }
}
