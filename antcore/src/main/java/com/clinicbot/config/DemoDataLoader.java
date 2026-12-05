package com.clinicbot.config;

import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.ChatbotAgent;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.FunnelEvent;
import com.clinicbot.domain.KnowledgeChunk;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.ChatbotAgentRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.FunnelEventRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PortalUserRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.MarketplaceService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.RagService;
import com.clinicbot.service.TenantService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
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

    /** Fake WhatsApp customer waiting on agent Aina. Not the clinic's own number. */
    static final String SAMPLE_WAITING_USER = "60111000011";
    /** Fake WhatsApp customer already answered by Aina, including one cache hit. */
    static final String SAMPLE_ANSWERED_USER = "60111000022";
    /** Fake Facebook customer answered by Mei. */
    static final String SAMPLE_FACEBOOK_USER = "fb-user-mei-1001";
    static final String SAMPLE_AGENT_WHATSAPP = "Aina";
    static final String SAMPLE_AGENT_FACEBOOK = "Mei";
    static final String SAMPLE_KNOWLEDGE_TITLE = "Sample opening hours";
    static final String SAMPLE_FACEBOOK_PAGE = "100000000000001";
    static final String SAMPLE_FACEBOOK_NAME = "Demo Clinic Page";

    private final TenantRepository tenantRepository;
    private final TenantService tenantService;
    private final RagService ragService;
    private final PortalAuthService portalAuthService;
    private final MarketplaceService marketplaceService;
    private final LeadRepository leadRepository;
    private final FunnelEventRepository funnelEventRepository;
    private final ChatbotAgentRepository chatbotAgentRepository;
    private final PortalUserRepository portalUserRepository;
    private final ChatLogRepository chatLogRepository;
    private final KnowledgeChunkRepository knowledgeChunkRepository;
    private final CompanyChannelRepository companyChannelRepository;

    public DemoDataLoader(TenantRepository tenantRepository,
                          TenantService tenantService,
                          RagService ragService,
                          PortalAuthService portalAuthService,
                          MarketplaceService marketplaceService,
                          LeadRepository leadRepository,
                          FunnelEventRepository funnelEventRepository,
                          ChatbotAgentRepository chatbotAgentRepository,
                          PortalUserRepository portalUserRepository,
                          ChatLogRepository chatLogRepository,
                          KnowledgeChunkRepository knowledgeChunkRepository,
                          CompanyChannelRepository companyChannelRepository) {
        this.tenantRepository = tenantRepository;
        this.tenantService = tenantService;
        this.ragService = ragService;
        this.portalAuthService = portalAuthService;
        this.marketplaceService = marketplaceService;
        this.leadRepository = leadRepository;
        this.funnelEventRepository = funnelEventRepository;
        this.chatbotAgentRepository = chatbotAgentRepository;
        this.portalUserRepository = portalUserRepository;
        this.chatLogRepository = chatLogRepository;
        this.knowledgeChunkRepository = knowledgeChunkRepository;
        this.companyChannelRepository = companyChannelRepository;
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
            nuvo.setColony(colonyForNuvoClinic());
            nuvo.setTokenQuotaMonth(tokenQuotaForNuvoClinic());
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
        antcore.setIndustryTemplate("technology");
        tenantRepository.save(antcore);
        portalAuthService.ensureAntcoreLogo(antcore);
        portalAuthService.ensureAccount(antcore, "darryllim", "Darryl Lim", "password@123");
        portalAuthService.ensureAccount(antcore, "angelineang", "Angeline Ang", "password@123");
        portalAuthService.assignRole("darryllim", "owner");
        portalAuthService.assignRole("angelineang", "admin");
        portalAuthService.ensureSiteOwners();
        portalAuthService.backfillUsernames();
        ensureNuvoChatbot();
        retargetAzureOpenAi();
        ensureAgentCardSample();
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

    /**
     * Colony stored for Nuvo Clinic (Raine Lim, tenant code demo-clinic).
     * Canopy is the existing top tier. A blank value would otherwise stay sprout.
     */
    static String colonyForNuvoClinic() {
        return "canopy";
    }

    /** Monthly token quota stored with the Canopy colony. The billing cards use the same number. */
    static int tokenQuotaForNuvoClinic() {
        return 50000000;
    }

    /** Value the create dialog stores for Chatty & Warm. */
    static String personalityForNuvoChatbot() {
        return "chatty";
    }

    /** ChatGPT, the direct OpenAI model, when the create dialog does not send a provider. */
    static String providerForNuvoChatbot() {
        return "openai";
    }

    /** True when a stored provider is the removed Azure OpenAI engine. */
    static boolean isAzureOpenAi(String provider) {
        if (provider == null) {
            return false;
        }
        String key = provider.trim().toLowerCase().replace('_', '-');
        return "azure-openai".equals(key) || "azure".equals(key);
    }

    /**
     * One chatbot for Nuvo Clinic. Name, then the rainelim login, then slug demo-clinic.
     * Skips the insert when that tenant already has a chatbot. Does not touch other companies.
     */
    private void ensureNuvoChatbot() {
        Tenant tenant = nuvoTenant();
        if (tenant == null || tenant.getId() == null) {
            log.info("Nuvo Clinic chatbot skipped: no matching tenant");
            return;
        }
        if (!chatbotAgentRepository.findByTenantIdOrderByIdDesc(tenant.getId()).isEmpty()) {
            log.info("Nuvo Clinic chatbot already present for tenant id={}", tenant.getId());
            return;
        }
        ChatbotAgent agent = new ChatbotAgent();
        agent.setTenantId(tenant.getId());
        agent.setName("Nuvo Clinic");
        agent.setIndustry(industryForNuvoClinic());
        agent.setLanguage("en");
        agent.setLlmProvider(providerForNuvoChatbot());
        agent.setGreeting("");
        agent.setPersonality(personalityForNuvoChatbot());
        agent.setBusinessContext("");
        agent = chatbotAgentRepository.save(agent);
        log.info("Created Nuvo Clinic chatbot id={} for tenant id={}", agent.getId(), tenant.getId());
    }

    /**
     * Every chatbot still stored as azure-openai uses ChatGPT.
     * Safe to run more than once. Does not delete agents or change other providers.
     */
    private void retargetAzureOpenAi() {
        int moved = 0;
        for (ChatbotAgent agent : chatbotAgentRepository.findAll()) {
            if (!isAzureOpenAi(agent.getLlmProvider())) {
                continue;
            }
            agent.setLlmProvider(providerForNuvoChatbot());
            chatbotAgentRepository.save(agent);
            moved++;
        }
        if (moved > 0) {
            log.info("Moved {} chatbot agent(s) from azure-openai to openai", Integer.valueOf(moved));
        }
    }

    private Tenant nuvoTenant() {
        Tenant named = null;
        Tenant bySlug = null;
        for (Tenant tenant : tenantRepository.findAll()) {
            String name = tenant.getName() == null ? "" : tenant.getName().trim().toLowerCase();
            if (named == null && "nuvo clinic".equals(name)) {
                named = tenant;
            }
            if (bySlug == null && "demo-clinic".equals(tenant.getCode())) {
                bySlug = tenant;
            }
        }
        if (named != null) {
            return named;
        }
        Long rainelimTenantId = portalUserRepository.findTenantIdByUsernameIgnoreCase("rainelim").orElse(null);
        if (rainelimTenantId != null) {
            Tenant byLogin = tenantRepository.findById(rainelimTenantId).orElse(null);
            if (byLogin != null) {
                return byLogin;
            }
        }
        return bySlug;
    }

    /** Sets the receptionist persona on demo-clinic and saves that row only. */
    private void applyDemoClinicPersona(Tenant tenant) {
        tenant.setPersonaPrompt(DEMO_CLINIC_PERSONA);
        tenantRepository.save(tenant);
    }

    /**
     * Two demo agents and three conversations so the chatbot cards differ.
     * Safe to run again: an existing agent name, chat, knowledge title, or Facebook row is left as it is.
     * Does not change the clinic persona or any booking.
     */
    private void ensureAgentCardSample() {
        Tenant tenant = nuvoTenant();
        if (tenant == null || tenant.getId() == null) {
            return;
        }
        ChatbotAgent aina = ensureNamedAgent(tenant, SAMPLE_AGENT_WHATSAPP, "chatty",
                "Hi, I'm Aina from the demo clinic.",
                "Sample WhatsApp desk. Not a real person.");
        ChatbotAgent mei = ensureNamedAgent(tenant, SAMPLE_AGENT_FACEBOOK, "professional",
                "Hi, I'm Mei. I reply on the demo Facebook page.",
                "Sample Facebook desk. Not a real person.");
        ensureSampleKnowledge(tenant);
        ensureSampleFacebook(tenant);
        Instant now = Instant.now();
        Instant until = now.plus(30, ChronoUnit.DAYS);
        List<ChatLog> waiting = new ArrayList<ChatLog>();
        waiting.add(sampleLog("Can I book a hydrafacial tomorrow?", "", false, 0, now));
        ensureSampleThread(tenant, aina, SAMPLE_WAITING_USER, "Aina Tan", SAMPLE_WAITING_USER,
                "whatsapp", until, waiting);
        List<ChatLog> answered = new ArrayList<ChatLog>();
        answered.add(sampleLog("How long is a hydrafacial?",
                "About 45 minutes, with no downtime. This is a sample reply.",
                true, 0, now.minus(2, ChronoUnit.MINUTES)));
        answered.add(sampleLog("Do you have a slot on Friday?",
                "Friday at 2pm is open on the demo calendar.",
                false, 18, now.minus(1, ChronoUnit.MINUTES)));
        ensureSampleThread(tenant, aina, SAMPLE_ANSWERED_USER, "Farid Demo", SAMPLE_ANSWERED_USER,
                "whatsapp", until, answered);
        List<ChatLog> facebook = new ArrayList<ChatLog>();
        facebook.add(sampleLog("Do you treat acne scars?",
                "We can look at that in a consultation. This is a sample reply.",
                false, 22, now.minus(30, ChronoUnit.SECONDS)));
        ensureSampleThread(tenant, mei, SAMPLE_FACEBOOK_USER, "Mei Lim", null,
                "facebook", until, facebook);
        log.info("Sample agent cards checked for tenant id={}: {} on WhatsApp, {} on Facebook",
                tenant.getId(), SAMPLE_AGENT_WHATSAPP, SAMPLE_AGENT_FACEBOOK);
    }

    private ChatbotAgent ensureNamedAgent(Tenant tenant, String name, String personality,
                                          String greeting, String context) {
        for (ChatbotAgent agent : chatbotAgentRepository.findByTenantIdOrderByIdDesc(tenant.getId())) {
            if (agent.getName() != null && name.equals(agent.getName().trim())) {
                return agent;
            }
        }
        ChatbotAgent agent = new ChatbotAgent();
        agent.setTenantId(tenant.getId());
        agent.setName(name);
        agent.setIndustry(industryForNuvoClinic());
        agent.setLanguage("en");
        agent.setLlmProvider(providerForNuvoChatbot());
        agent.setGreeting(greeting);
        agent.setPersonality(personality);
        agent.setBusinessContext(context);
        agent = chatbotAgentRepository.save(agent);
        log.info("Created sample chatbot {} id={} for tenant id={}", name, agent.getId(), tenant.getId());
        return agent;
    }

    private void ensureSampleKnowledge(Tenant tenant) {
        for (KnowledgeChunk chunk : knowledgeChunkRepository.findByTenantId(tenant.getId())) {
            if (chunk.getTitle() != null && SAMPLE_KNOWLEDGE_TITLE.equals(chunk.getTitle().trim())) {
                return;
            }
        }
        KnowledgeChunk chunk = new KnowledgeChunk();
        chunk.setTenantId(tenant.getId());
        chunk.setTitle(SAMPLE_KNOWLEDGE_TITLE);
        chunk.setDocumentTitle(SAMPLE_KNOWLEDGE_TITLE);
        chunk.setSource("seed");
        chunk.setContent("Demo Clinic sample knowledge: open Tuesday to Sunday, 10:00 to 19:00. Not a real clinic.");
        knowledgeChunkRepository.save(chunk);
        log.info("Stored sample knowledge '{}' for tenant id={}", SAMPLE_KNOWLEDGE_TITLE, tenant.getId());
    }

    /** A display-only Facebook page. No token, so a later refresh does not call Facebook. */
    private void ensureSampleFacebook(Tenant tenant) {
        if (companyChannelRepository.findByTenantIdAndPlatform(tenant.getId(), "facebook").isPresent()) {
            return;
        }
        CompanyChannel channel = new CompanyChannel();
        channel.setTenantId(tenant.getId());
        channel.setPlatform("facebook");
        channel.setPageId(SAMPLE_FACEBOOK_PAGE);
        channel.setAccountName(SAMPLE_FACEBOOK_NAME);
        channel.setSyncedAt(Instant.now());
        companyChannelRepository.save(channel);
        log.info("Stored sample Facebook page {} for tenant id={}", SAMPLE_FACEBOOK_PAGE, tenant.getId());
    }

    private void ensureSampleThread(Tenant tenant, ChatbotAgent agent, String waUser, String name, String phone,
                                    String channel, Instant until, List<ChatLog> rows) {
        if (agent == null || agent.getId() == null || rows == null || rows.isEmpty()) {
            return;
        }
        if (!chatLogRepository.findByTenantIdAndWaUserOrderByCreatedAtAsc(tenant.getId(), waUser).isEmpty()) {
            return;
        }
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        if (lead == null) {
            lead = new Lead();
            lead.setTenantId(tenant.getId());
            lead.setWaUser(waUser);
            lead.setStatus(LeadStatus.NEW);
        }
        lead.setName(name);
        lead.setPhone(phone);
        lead.setChannel(channel);
        lead.setChatbotAgentId(agent.getId());
        lead.setChatbotAgentUntil(until);
        lead.setChatbotAgentIntroduced(Boolean.TRUE);
        lead.setHandover(false);
        Instant latest = rows.get(0).getCreatedAt();
        for (int i = 0; i < rows.size(); i++) {
            Instant at = rows.get(i).getCreatedAt();
            if (at != null && (latest == null || at.isAfter(latest))) {
                latest = at;
            }
        }
        lead.setLastMessageAt(latest == null ? Instant.now() : latest);
        leadRepository.save(lead);
        for (int i = 0; i < rows.size(); i++) {
            ChatLog row = rows.get(i);
            row.setTenantId(tenant.getId());
            row.setWaUser(waUser);
            row.setChatbotAgentId(agent.getId());
            row.setChatbotAgentName(agent.getName());
            chatLogRepository.save(row);
        }
    }

    private static ChatLog sampleLog(String question, String answer, boolean cacheHit, int tokens, Instant at) {
        ChatLog logRow = new ChatLog();
        logRow.setQuestion(question);
        logRow.setAnswer(answer);
        logRow.setEmotion("neutral");
        logRow.setCacheHit(cacheHit);
        logRow.setTokensUsed(tokens);
        logRow.setCreatedAt(at);
        return logRow;
    }
}
