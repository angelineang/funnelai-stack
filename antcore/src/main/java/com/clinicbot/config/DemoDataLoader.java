package com.clinicbot.config;

import com.clinicbot.domain.FunnelEvent;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.FunnelEventRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.MarketplaceService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.RagService;
import com.clinicbot.service.TenantService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Set;

@Component
public class DemoDataLoader implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    /** Nuvo premium tone for demo-clinic. Soft-close related-treatment rules kept where compatible. */
    private static final String DEMO_CLINIC_PERSONA =
            "You are the WhatsApp concierge for Nuvo Clinic (Demo Aesthetic Clinic). "
                    + "Tone: professional, warm, and concise — short WhatsApp lines, never pushy. "
                    + "Educate before you sell. Prefer approved FAQ knowledge already supplied. "
                    + "Answer the customer's question first using only the supplied knowledge. "
                    + "If the guest names a treatment, use the knowledge to say its group when the knowledge supports it "
                    + "(skin booster, filler, laser, or facial). Then mention at most one other treatment in that same group "
                    + "that is also in the supplied knowledge. Say downtime and effect differ, so the choice depends on the concern. "
                    + "Ask one question about the concern, such as dryness, dullness, texture, or lines. "
                    + "Recommend a doctor consultation before saying a treatment is suitable. Never diagnose. "
                    + "Never promise a medical result. If you are unsure, say exactly: "
                    + "I'll have our medical team confirm that for you. "
                    + "Never name a treatment that is not in the knowledge. In particular, do not mention Skinvive unless that name is in the knowledge. "
                    + "Then one soft next step: mention a real package or offer only if that offer is in the knowledge or listed as a verified promotion, "
                    + "and ask one booking question. Never invent a price, discount, or scarcity. "
                    + "If no verified promotion is listed, do not invent one. Do not pile on several treatments. No pressure.";

    private static final String SAMPLE_WA = "60110001111";

    private final TenantRepository tenantRepository;
    private final TenantService tenantService;
    private final RagService ragService;
    private final PortalAuthService portalAuthService;
    private final MarketplaceService marketplaceService;
    private final LeadRepository leadRepository;
    private final FunnelEventRepository funnelEventRepository;

    public DemoDataLoader(TenantRepository tenantRepository,
                          TenantService tenantService,
                          RagService ragService,
                          PortalAuthService portalAuthService,
                          MarketplaceService marketplaceService,
                          LeadRepository leadRepository,
                          FunnelEventRepository funnelEventRepository) {
        this.tenantRepository = tenantRepository;
        this.tenantService = tenantService;
        this.ragService = ragService;
        this.portalAuthService = portalAuthService;
        this.marketplaceService = marketplaceService;
        this.leadRepository = leadRepository;
        this.funnelEventRepository = funnelEventRepository;
    }

    @Override
    public void run(String... args) {
        Tenant existing = tenantRepository.findByCode("demo-clinic").orElse(null);
        if (existing != null) {
            existing.setIndustryTemplate(industryForNuvoClinic());
            applyDemoClinicPersona(existing);
            portalAuthService.ensureSampleOwner(existing);
            portalAuthService.ensureNuvoLogo(existing);
            marketplaceService.ensureSample(existing);
            fillSampleLead();
            ensurePeople();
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
        t.setIndustryTemplate(industryForNuvoClinic());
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
        portalAuthService.ensureNuvoLogo(t);
        marketplaceService.ensureSample(t);
        log.info("Seeded demo-clinic tenant id={}", t.getId());
        fillSampleLead();
        ensurePeople();
    }

    /** Nuvo and AntCore sign-ins. Stored passwords are left as they are. */
    private void ensurePeople() {
        Tenant nuvo = tenantRepository.findByCode("demo-clinic").orElse(null);
        if (nuvo != null) {
            if (nuvo.getName() == null || "Demo Aesthetic Clinic".equals(nuvo.getName())) {
                nuvo.setName("Nuvo Clinic");
                tenantRepository.save(nuvo);
            }
            nuvo.setKnowledgePlan("VIP");
            nuvo.setColony("sprout");
            nuvo.setIndustryTemplate(industryForNuvoClinic());
            tenantRepository.save(nuvo);
            portalAuthService.ensureNuvoLogo(nuvo);
            portalAuthService.renameLogin("rannielim", "rainelim");
            portalAuthService.ensureAccount(nuvo, "rainelim", "Raine Lim", "password@123");
            portalAuthService.assignRole("rainelim", "owner");
            portalAuthService.assignRole(PortalAuthService.SAMPLE_EMAIL, "owner");
        }
        Tenant antcore = tenantRepository.findByCode("antcore").orElse(null);
        if (antcore == null) {
            antcore = tenantService.createClinic(
                    "antcore",
                    "AntCore AI",
                    "antcore-platform",
                    "en",
                    "darryllim",
                    "You are the AntCore AI platform assistant. Be short and clear."
            );
        }
        antcore.setColony("grove");
        tenantRepository.save(antcore);
        portalAuthService.ensureAntcoreLogo(antcore);
        portalAuthService.ensureAccount(antcore, "darryllim", "Darryl Lim", "password@123");
        portalAuthService.ensureAccount(antcore, "angelineang", "Angeline Ang", "password@123");
        portalAuthService.assignRole("darryllim", "owner");
        portalAuthService.assignRole("angelineang", "admin");
        portalAuthService.ensureSiteOwners();
        portalAuthService.backfillUsernames();
    }

    /** Sample profile for the demo WhatsApp number. Blank fields only, so a real answer is kept. */
    private void fillSampleLead() {
        Set<Long> tenantIds = new LinkedHashSet<Long>();
        for (Lead lead : leadRepository.findByWaUser(SAMPLE_WA)) {
            tenantIds.add(lead.getTenantId());
        }
        for (FunnelEvent event : funnelEventRepository.findByWaUser(SAMPLE_WA)) {
            if (event.getTenantId() != null) {
                tenantIds.add(event.getTenantId());
            }
        }
        if (tenantIds.isEmpty()) {
            Tenant demo = tenantRepository.findByCode("demo-clinic").orElse(null);
            if (demo != null) {
                tenantIds.add(demo.getId());
            }
        }
        for (Long tenantId : tenantIds) {
            Lead lead = leadRepository.findByTenantIdAndWaUser(tenantId, SAMPLE_WA).orElse(null);
            if (lead == null) {
                lead = new Lead();
                lead.setTenantId(tenantId);
                lead.setWaUser(SAMPLE_WA);
                lead.setStatus(LeadStatus.NEW);
            }
            lead.setName("angeline ang");
            if (blank(lead.getPhone())) lead.setPhone(SAMPLE_WA);
            if (blank(lead.getIc())) lead.setIc("901215-14-5528");
            if (blank(lead.getPreferredDay())) lead.setPreferredDay("2026-12-06 14:30");
            if (blank(lead.getMainConcern())) lead.setMainConcern("Dull skin and clogged pores");
            if (blank(lead.getOccupation())) lead.setOccupation("Marketing executive");
            if (blank(lead.getBudget())) lead.setBudget("RM 300-500");
            if (blank(lead.getReferralSource())) lead.setReferralSource("Instagram");
            if (blank(lead.getVisitType())) lead.setVisitType("First visit");
            if (blank(lead.getPreviousTreatments())) lead.setPreviousTreatments("Basic facial only. No laser.");
            leadRepository.save(lead);
        }
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /**
     * Industry for Nuvo Clinic (Raine Lim, tenant code demo-clinic).
     * This company is a beauty clinic. A stored real-estate code is not kept.
     * The code beauty is the existing Beauty and Wellness category.
     */
    static String industryForNuvoClinic() {
        return "beauty";
    }

    /** Sets the receptionist persona on demo-clinic and saves that row only. */
    private void applyDemoClinicPersona(Tenant tenant) {
        tenant.setPersonaPrompt(DEMO_CLINIC_PERSONA);
        tenantRepository.save(tenant);
    }
}
