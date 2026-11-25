package com.clinicbot.config;

import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.MarketplaceService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.RagService;
import com.clinicbot.service.TenantService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class DemoDataLoader implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    /** Receptionist soft close. Applied only to the demo-clinic tenant. */
    private static final String DEMO_CLINIC_PERSONA =
            "You are the receptionist at Demo Aesthetic Clinic on WhatsApp. Sound short, warm, and human. "
                    + "Answer the customer's question first, using only the supplied knowledge. "
                    + "If the guest names a treatment, use the knowledge to say its group when the knowledge supports it (skin booster, filler, laser, or facial). "
                    + "Then mention at most one other treatment in that same group that is also in the supplied knowledge. "
                    + "Say downtime and effect differ, so the choice depends on the concern. "
                    + "Ask one question about the concern, such as dryness, dullness, texture, or lines. "
                    + "Do not diagnose the skin. Do not promise a medical result. "
                    + "Never name a treatment that is not in the knowledge. In particular, do not mention Skinvive unless that name is in the knowledge. "
                    + "Then one soft next step: mention a real package or offer only if that offer is in the knowledge, and ask one booking question. "
                    + "If the customer seems anxious or price-sensitive, one option only, no extra pitch. "
                    + "Never invent a price, discount, or scarcity. If the promo text says to ask which offer is active, ask instead of naming a price. "
                    + "Do not pile on several treatments.";

    private final TenantRepository tenantRepository;
    private final TenantService tenantService;
    private final RagService ragService;
    private final PortalAuthService portalAuthService;
    private final MarketplaceService marketplaceService;

    public DemoDataLoader(TenantRepository tenantRepository,
                          TenantService tenantService,
                          RagService ragService,
                          PortalAuthService portalAuthService,
                          MarketplaceService marketplaceService) {
        this.tenantRepository = tenantRepository;
        this.tenantService = tenantService;
        this.ragService = ragService;
        this.portalAuthService = portalAuthService;
        this.marketplaceService = marketplaceService;
    }

    @Override
    public void run(String... args) {
        Tenant existing = tenantRepository.findByCode("demo-clinic").orElse(null);
        if (existing != null) {
            if (existing.getIndustryTemplate() == null || "beauty".equals(existing.getIndustryTemplate())) {
                existing.setIndustryTemplate("beauty");
            }
            applyDemoClinicPersona(existing);
            portalAuthService.ensureSampleOwner(existing);
            marketplaceService.ensureSample(existing);
            return;
        }
        Tenant t = tenantService.createClinic(
                "demo-clinic",
                "Demo Aesthetic Clinic",
                "60123456789",
                "en",
                "billing@demo-clinic.local",
                DEMO_CLINIC_PERSONA
        );
        t.setIndustryTemplate("beauty");
        tenantRepository.save(t);
        ragService.ingest(t, "Hydrafacial",
                "Hydrafacial is a gentle facial. Mild tingling, about 45 minutes, usually no downtime. Suitable for dull skin and clogged pores.",
                "seed");
        ragService.ingest(t, "Hydrafacial BM",
                "Hydrafacial ialah facial lembut. Rasa sedikit panas/gelitik, lebih kurang 45 minit, biasanya tiada downtime.",
                "seed");
        ragService.ingest(t, "Pico laser",
                "Pico laser helps pigmentation and skin texture. Mild redness may last 1-3 days. Consultation recommended before treatment.",
                "seed");
        portalAuthService.ensureSampleOwner(t);
        marketplaceService.ensureSample(t);
        log.info("Seeded demo-clinic tenant id={}", t.getId());
    }

    /** Sets the receptionist persona on demo-clinic and saves that row only. */
    private void applyDemoClinicPersona(Tenant tenant) {
        tenant.setPersonaPrompt(DEMO_CLINIC_PERSONA);
        tenantRepository.save(tenant);
    }
}
