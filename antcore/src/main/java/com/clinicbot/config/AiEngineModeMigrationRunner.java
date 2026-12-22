package com.clinicbot.config;

import com.clinicbot.domain.LlmMode;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.CompanyModelKeyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * One-time AI Engine mode migration + BYOK key encryption on startup.
 *
 * Tenants whose mode was never set explicitly keep today's behaviour with no
 * surprise spend: saved keys -> BYOK, no keys -> PLATFORM (Smart Routing).
 * llm_mode_explicit is then set, so later mode switches (including switching
 * back to Smart with keys kept) are never overwritten on restart.
 * Legacy plaintext company keys are encrypted in place.
 */
@Component
public class AiEngineModeMigrationRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AiEngineModeMigrationRunner.class);

    private final TenantRepository tenantRepository;
    private final CompanyModelKeyService companyModelKeyService;

    public AiEngineModeMigrationRunner(TenantRepository tenantRepository,
                                       CompanyModelKeyService companyModelKeyService) {
        this.tenantRepository = tenantRepository;
        this.companyModelKeyService = companyModelKeyService;
    }

    @Override
    @Transactional
    public void run(String... args) {
        try {
            companyModelKeyService.migratePlaintextKeys();
        } catch (RuntimeException ex) {
            log.warn("Company model key encryption migration skipped: {}", ex.getMessage());
        }
        int migrated = 0;
        for (Tenant tenant : tenantRepository.findAll()) {
            if (tenant.isLlmModeExplicit()) {
                continue;
            }
            boolean hasKeys = !companyModelKeyService.savedProviders(tenant.getId()).isEmpty();
            tenant.setLlmMode(hasKeys ? LlmMode.BYOK : LlmMode.PLATFORM);
            tenant.setLlmModeExplicit(true);
            tenantRepository.save(tenant);
            companyModelKeyService.audit(tenant.getId(), "system", "MIGRATION", null,
                    tenant.getLlmMode().name(),
                    hasKeys ? "Existing saved keys -> BYOK" : "No saved keys -> Smart Routing");
            migrated++;
        }
        if (migrated > 0) {
            log.info("AI Engine mode migration set explicit mode for {} tenant(s).", migrated);
        }
    }
}
