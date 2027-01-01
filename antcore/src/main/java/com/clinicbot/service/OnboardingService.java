package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.PaymentProperties;
import com.clinicbot.domain.BookingServiceItem;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.KnowledgeDocument;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WorkingHours;
import com.clinicbot.repository.BookingServiceItemRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.KnowledgeChunkRepository;
import com.clinicbot.repository.KnowledgeDocumentRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WorkingHoursRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Six-step onboarding wizard state, saved on the tenant so progress resumes
 * across sessions: 1 business profile + industry template, 2 connect
 * channels, 3 import knowledge, 4 import contacts, 5 booking calendar,
 * 6 go-live health check. Steps can be skipped; the dashboard banner shows
 * until go-live completes. Health is derived from real tenant state, never
 * from the saved step flags alone.
 */
@Service
public class OnboardingService {

    public static final int TOTAL_STEPS = 6;
    static final String DEFAULT_PERSONA =
            "You are a warm WhatsApp receptionist for this business. Be short and kind. Answer from the company notes.";
    static final int MAX_IMPORT_ROWS = 1000;

    private final TenantRepository tenantRepository;
    private final CompanyChannelRepository channelRepository;
    private final KnowledgeDocumentRepository documentRepository;
    private final KnowledgeChunkRepository chunkRepository;
    private final LeadRepository leadRepository;
    private final BookingServiceItemRepository serviceRepository;
    private final WorkingHoursRepository hoursRepository;
    private final PromotionRepository promotionRepository;
    private final KnowledgeIngestService knowledgeIngestService;
    private final PaymentProperties paymentProperties;
    private final AppProperties appProperties;
    private final StripePriceSyncService stripePriceSyncService;

    @Autowired
    public OnboardingService(TenantRepository tenantRepository,
                             CompanyChannelRepository channelRepository,
                             KnowledgeDocumentRepository documentRepository,
                             KnowledgeChunkRepository chunkRepository,
                             LeadRepository leadRepository,
                             BookingServiceItemRepository serviceRepository,
                             WorkingHoursRepository hoursRepository,
                             PromotionRepository promotionRepository,
                             KnowledgeIngestService knowledgeIngestService,
                             PaymentProperties paymentProperties,
                             AppProperties appProperties,
                             StripePriceSyncService stripePriceSyncService) {
        this.tenantRepository = tenantRepository;
        this.channelRepository = channelRepository;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.leadRepository = leadRepository;
        this.serviceRepository = serviceRepository;
        this.hoursRepository = hoursRepository;
        this.promotionRepository = promotionRepository;
        this.knowledgeIngestService = knowledgeIngestService;
        this.paymentProperties = paymentProperties;
        this.appProperties = appProperties;
        this.stripePriceSyncService = stripePriceSyncService;
    }

    /** Test/legacy constructor: billing/Stripe facts read as not configured. */
    public OnboardingService(TenantRepository tenantRepository,
                             CompanyChannelRepository channelRepository,
                             KnowledgeDocumentRepository documentRepository,
                             KnowledgeChunkRepository chunkRepository,
                             LeadRepository leadRepository,
                             BookingServiceItemRepository serviceRepository,
                             WorkingHoursRepository hoursRepository,
                             PromotionRepository promotionRepository,
                             KnowledgeIngestService knowledgeIngestService) {
        this(tenantRepository, channelRepository, documentRepository, chunkRepository, leadRepository,
                serviceRepository, hoursRepository, promotionRepository, knowledgeIngestService,
                null, null, null);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> state(Tenant tenant) {
        return view(tenant, null);
    }

    /** Step 1: save the business profile, seed industry suggestions, mark done. */
    @Transactional
    public Map<String, Object> saveProfile(Tenant tenant, Map<String, Object> body) {
        String name = text(body, "name");
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Add your business name.");
        }
        String industry = text(body, "industry").toLowerCase();
        if (!IndustryCatalog.known(industry)) {
            throw new IllegalArgumentException("Pick an industry template.");
        }
        tenant.setName(name);
        tenant.setIndustryTemplate(industry);
        tenant.setBusinessDescription(emptyToNull(text(body, "description")));
        tenant.setBusinessAddress(emptyToNull(text(body, "address")));
        tenant.setBusinessPhone(emptyToNull(text(body, "phone")));
        tenant.setBusinessWebsite(emptyToNull(text(body, "website")));
        String locale = text(body, "locale").toLowerCase();
        if ("en".equals(locale) || "ms".equals(locale) || "zh".equals(locale)) {
            tenant.setLocale(locale);
        }
        // Business type (P1d): same column the Catalog page controls.
        // Absent/blank keeps the current value; the controller owner-gates
        // an actual change.
        String businessType = CatalogService.normalizeType(text(body, "businessType"));
        if (businessType != null && !businessType.equals(CatalogService.typeOf(tenant))) {
            tenant.setBusinessType(businessType);
            tenant.setBusinessTypeSetAt(Instant.now());
        }
        Map<String, Object> seeded = seedTemplate(tenant, industry);
        markDone(tenant, 1);
        advanceTo(tenant, 2);
        tenantRepository.save(tenant);
        return view(tenant, seeded);
    }

    /**
     * Seed knowledge / promo draft / persona suggestions for the industry.
     * Never overwrites: existing knowledge (same document key), an existing
     * promo with the same title, and a customised persona are all kept.
     */
    Map<String, Object> seedTemplate(Tenant tenant, String industry) {
        Map<String, Object> seeded = new LinkedHashMap<String, Object>();
        seeded.put("knowledge", Boolean.FALSE);
        seeded.put("promo", Boolean.FALSE);
        seeded.put("persona", Boolean.FALSE);
        if (industry.equals(tenant.getOnboardingSeededIndustry())) {
            return seeded;
        }
        IndustryTemplates.Template template = IndustryTemplates.forIndustry(industry);
        String documentKey = "onboarding-template-" + industry;
        if (documentRepository.findByTenantIdAndDocumentKey(tenant.getId(), documentKey).isEmpty()) {
            try {
                knowledgeIngestService.ingestText(tenant, template.knowledgeTitle,
                        template.knowledgeContent, "onboarding-template", documentKey);
                seeded.put("knowledge", Boolean.TRUE);
            } catch (RuntimeException ex) {
                // Quota or ingest failure must not block saving the profile;
                // the suggestion simply was not seeded.
                seeded.put("knowledgeError", ex.getMessage());
            }
        }
        boolean promoExists = false;
        for (Promotion promo : promotionRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (template.promoTitle.equals(promo.getTitle())) {
                promoExists = true;
                break;
            }
        }
        if (!promoExists) {
            Promotion promo = new Promotion();
            promo.setTenantId(tenant.getId());
            promo.setTitle(template.promoTitle);
            promo.setDetails(template.promoDetails);
            promo.setActive(false);
            promotionRepository.save(promo);
            seeded.put("promo", Boolean.TRUE);
        }
        String persona = tenant.getPersonaPrompt();
        if (persona == null || persona.trim().isEmpty() || DEFAULT_PERSONA.equals(persona.trim())) {
            tenant.setPersonaPrompt(template.persona);
            seeded.put("persona", Boolean.TRUE);
        }
        tenant.setOnboardingSeededIndustry(industry);
        return seeded;
    }

    /** Save progress: action done | skip | goto for a step; resume point persists. */
    @Transactional
    public Map<String, Object> progress(Tenant tenant, int step, String action) {
        if (step < 1 || step > TOTAL_STEPS) {
            throw new IllegalArgumentException("Unknown onboarding step.");
        }
        String act = action == null ? "" : action.trim().toLowerCase();
        if ("done".equals(act)) {
            markDone(tenant, step);
            advanceTo(tenant, Math.min(step + 1, TOTAL_STEPS));
        } else if ("skip".equals(act)) {
            if (step == TOTAL_STEPS) {
                throw new IllegalArgumentException("The go-live check cannot be skipped — finish or go back.");
            }
            Set<Integer> skipped = parseSteps(tenant.getOnboardingSkippedSteps());
            skipped.add(Integer.valueOf(step));
            tenant.setOnboardingSkippedSteps(joinSteps(skipped));
            advanceTo(tenant, Math.min(step + 1, TOTAL_STEPS));
        } else if ("goto".equals(act)) {
            tenant.setOnboardingStep(Integer.valueOf(step));
        } else {
            throw new IllegalArgumentException("Unknown onboarding action.");
        }
        tenantRepository.save(tenant);
        return view(tenant, null);
    }

    /** Record that the test-bot step ran (the reply itself comes from /api/ask). */
    @Transactional
    public Map<String, Object> markTested(Tenant tenant) {
        tenant.setOnboardingTestedAt(Instant.now());
        tenantRepository.save(tenant);
        return view(tenant, null);
    }

    /** Step 6 finish: only with no blockers, so the banner never hides a dead setup. */
    @Transactional
    public Map<String, Object> complete(Tenant tenant) {
        Map<String, Object> health = health(tenant, facts(tenant));
        @SuppressWarnings("unchecked")
        List<String> blockers = (List<String>) health.get("blockers");
        if (!blockers.isEmpty()) {
            throw new IllegalArgumentException("Fix the blockers before going live: " + join(blockers, ", ") + ".");
        }
        tenant.setOnboardingCompletedAt(Instant.now());
        markDone(tenant, TOTAL_STEPS);
        tenant.setOnboardingStep(Integer.valueOf(TOTAL_STEPS));
        tenantRepository.save(tenant);
        return view(tenant, null);
    }

    /**
     * Step 4: import contacts from CSV (name,phone[,email,opt_in,tag]).
     * Opt-in is only recorded with the owner's attestation, and an existing
     * opt-out (STOP) is never overwritten by an import.
     */
    @Transactional
    public Map<String, Object> importContacts(Tenant tenant, String csv, boolean optIn, boolean attested) {
        if (optIn && !attested) {
            throw new IllegalArgumentException(
                    "Confirm these contacts agreed to receive WhatsApp messages before importing them as opted in.");
        }
        List<List<String>> rows = parseCsv(csv == null ? "" : csv);
        int imported = 0;
        int updated = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<String>();
        Map<String, Integer> columns = null;
        int dataRows = 0;
        for (List<String> row : rows) {
            if (row.isEmpty() || allBlank(row)) {
                continue;
            }
            if (columns == null && isHeader(row)) {
                columns = headerColumns(row);
                continue;
            }
            if (++dataRows > MAX_IMPORT_ROWS) {
                errors.add("Only the first " + MAX_IMPORT_ROWS + " rows were imported.");
                break;
            }
            String name = cell(row, columns, "name", 0);
            String phone = normalizePhone(cell(row, columns, "phone", 1));
            if (phone == null) {
                skipped++;
                if (errors.size() < 5) {
                    errors.add("Skipped a row with an invalid phone: " + cell(row, columns, "phone", 1));
                }
                continue;
            }
            boolean rowOptIn = optIn && !"false".equalsIgnoreCase(cell(row, columns, "opt_in", 3))
                    && !"no".equalsIgnoreCase(cell(row, columns, "opt_in", 3))
                    && !"0".equals(cell(row, columns, "opt_in", 3));
            Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), phone).orElse(null);
            boolean isNew = lead == null;
            if (isNew) {
                lead = new Lead();
                lead.setTenantId(tenant.getId());
                lead.setWaUser(phone);
                lead.setStatus(LeadStatus.NEW);
                lead.setChannel("whatsapp");
                lead.setReferralSource("onboarding-import");
            }
            if (!name.isEmpty() && (lead.getName() == null || lead.getName().trim().isEmpty())) {
                lead.setName(name);
            }
            lead.setPhone(phone);
            String tag = cell(row, columns, "tag", 4);
            if (!tag.isEmpty() && (lead.getCrmTags() == null || lead.getCrmTags().trim().isEmpty())) {
                lead.setCrmTags(tag);
            }
            if (rowOptIn && !Boolean.FALSE.equals(lead.getWaOptIn())) {
                lead.setWaOptIn(Boolean.TRUE);
                lead.setWaOptInAt(Instant.now());
                lead.setWaOptInSource("import");
            }
            leadRepository.save(lead);
            if (isNew) {
                imported++;
            } else {
                updated++;
            }
        }
        if (imported + updated == 0) {
            throw new IllegalArgumentException("No valid contacts found. Use columns name,phone — one contact per row.");
        }
        markDone(tenant, 4);
        advanceTo(tenant, 5);
        tenantRepository.save(tenant);
        Map<String, Object> out = view(tenant, null);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("imported", Integer.valueOf(imported));
        result.put("updated", Integer.valueOf(updated));
        result.put("skipped", Integer.valueOf(skipped));
        result.put("errors", errors);
        out.put("importResult", result);
        return out;
    }

    /**
     * Go-live health from real tenant state only: profile, each channel
     * (WhatsApp phone id + WABA, Facebook login + Page + scopes, Instagram
     * login + scopes), real (non-template, non-failed) knowledge, contacts,
     * booking calendar + Google sync, billing/Stripe, and the bot test.
     * Score weights sum to 100. Blockers/warnings are also returned as
     * ordered checks with the exact step/page that fixes each one, plus a
     * single highest-priority next action.
     */
    Map<String, Object> health(Tenant tenant, Map<String, Object> facts) {
        List<Map<String, Object>> checks = new ArrayList<Map<String, Object>>();
        int score = 0;
        if (Boolean.TRUE.equals(facts.get("profileDone"))) {
            score += 10;
            checks.add(check("profile", "ok", 1, "onboarding", ""));
        } else {
            checks.add(check("profile", "blocker", 1, "onboarding", ""));
        }
        if (Boolean.TRUE.equals(facts.get("anyChannel"))) {
            score += 25;
            checks.add(check("channel", "ok", 2, "onboarding", ""));
        } else {
            checks.add(check("channel", "blocker", 2, "onboarding", ""));
        }
        // Channel accuracy warnings never hide behind "any channel connected".
        if (Boolean.TRUE.equals(facts.get("whatsappConnected"))
                && !Boolean.TRUE.equals(facts.get("wabaSet"))) {
            checks.add(check("waba", "warning", 2, "onboarding", ""));
        }
        if (Boolean.TRUE.equals(facts.get("facebookLoginOnly"))) {
            checks.add(check("facebookPage", "warning", 2, "dashboard", ""));
        }
        if (Boolean.TRUE.equals(facts.get("facebookScopesMissing"))) {
            checks.add(check("facebookScopes", "warning", 2, "dashboard",
                    String.valueOf(facts.get("facebookMissingScopes"))));
        }
        if (Boolean.TRUE.equals(facts.get("instagramScopesMissing"))) {
            checks.add(check("instagramScopes", "warning", 2, "dashboard",
                    String.valueOf(facts.get("instagramMissingScopes"))));
        }
        if (((Number) facts.get("knowledgeCount")).longValue() > 0) {
            score += 20;
            checks.add(check("knowledge", "ok", 3, "knowledge", ""));
        } else if (((Number) facts.get("templateKnowledgeCount")).longValue() > 0) {
            // Starter template alone is not the business's real knowledge.
            checks.add(check("knowledgeTemplateOnly", "blocker", 3, "knowledge", ""));
        } else {
            checks.add(check("knowledge", "blocker", 3, "knowledge", ""));
        }
        if (((Number) facts.get("failedKnowledgeCount")).longValue() > 0) {
            checks.add(check("knowledgeFailed", "warning", 3, "knowledge",
                    String.valueOf(facts.get("failedKnowledgeCount"))));
        }
        if (((Number) facts.get("contactCount")).longValue() > 0) {
            score += 10;
            checks.add(check("contacts", "ok", 4, "crm", ""));
        } else {
            checks.add(check("contacts", "warning", 4, "onboarding", ""));
        }
        if (Boolean.TRUE.equals(facts.get("calendarReady"))) {
            score += 15;
            checks.add(check("calendar", "ok", 5, "calendar", ""));
        } else {
            checks.add(check("calendar", "warning", 5, "calendar",
                    String.valueOf(facts.get("calendarMissing"))));
        }
        if (Boolean.TRUE.equals(facts.get("googleSyncError"))) {
            checks.add(check("googleCalendarError", "warning", 5, "calendar",
                    String.valueOf(facts.get("googleSyncErrorMessage"))));
        } else if (Boolean.TRUE.equals(facts.get("calendarReady"))
                && !Boolean.TRUE.equals(facts.get("googleConnected"))) {
            checks.add(check("googleCalendar", "warning", 5, "calendar", ""));
        }
        if (Boolean.TRUE.equals(facts.get("billingActive"))) {
            score += 10;
            checks.add(check("billing", "ok", 6, "billing",
                    String.valueOf(facts.get("billingStatus"))));
        } else {
            checks.add(check("billing", "blocker", 6, "billing",
                    String.valueOf(facts.get("billingStatus"))));
        }
        if (!Boolean.TRUE.equals(facts.get("mockPayment"))
                && !Boolean.TRUE.equals(facts.get("stripeConfigured"))) {
            checks.add(check("stripeNotConfigured", "warning", 6, "billing", ""));
        } else if (!Boolean.TRUE.equals(facts.get("mockPayment"))
                && !Boolean.TRUE.equals(facts.get("stripeMyrConfigured"))) {
            checks.add(check("stripePrices", "warning", 6, "billing", ""));
        }
        if (tenant.getOnboardingTestedAt() != null) {
            score += 10;
            checks.add(check("testBot", "ok", 6, "onboarding", ""));
        } else {
            checks.add(check("testBot", "warning", 6, "onboarding", ""));
        }
        if (Boolean.TRUE.equals(facts.get("autoConfirm"))) {
            checks.add(check("teamConfirm", "warning", 5, "calendar", ""));
        }
        List<String> blockers = new ArrayList<String>();
        List<String> warnings = new ArrayList<String>();
        Map<String, Object> nextAction = null;
        for (Map<String, Object> row : checks) {
            if ("blocker".equals(row.get("status"))) {
                blockers.add(String.valueOf(row.get("code")));
                if (nextAction == null) {
                    nextAction = row;
                }
            } else if ("warning".equals(row.get("status"))) {
                warnings.add(String.valueOf(row.get("code")));
            }
        }
        if (nextAction == null) {
            for (Map<String, Object> row : checks) {
                if ("warning".equals(row.get("status"))) {
                    nextAction = row;
                    break;
                }
            }
        }
        if (nextAction == null) {
            nextAction = tenant.getOnboardingCompletedAt() != null
                    ? check("dashboard", "ok", 6, "dashboard", "")
                    : check("goLive", "ok", 6, "onboarding", "");
        }
        Map<String, Object> health = new LinkedHashMap<String, Object>();
        health.put("score", Integer.valueOf(score));
        health.put("completionPercent", Integer.valueOf(score));
        health.put("blockers", blockers);
        health.put("warnings", warnings);
        health.put("checks", checks);
        health.put("nextAction", nextAction);
        health.put("ready", Boolean.valueOf(blockers.isEmpty()));
        return health;
    }

    private static Map<String, Object> check(String code, String status, int step,
                                             String fixPage, String detail) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("code", code);
        row.put("status", status);
        row.put("severity", status);
        row.put("step", Integer.valueOf(step));
        row.put("fixPage", fixPage);
        row.put("detail", detail == null || "null".equals(detail) ? "" : detail);
        return row;
    }

    private Map<String, Object> facts(Tenant tenant) {
        Map<String, Object> facts = new LinkedHashMap<String, Object>();
        Set<Integer> done = parseSteps(tenant.getOnboardingDoneSteps());
        facts.put("profileDone", Boolean.valueOf(done.contains(Integer.valueOf(1))
                && tenant.getName() != null && !tenant.getName().trim().isEmpty()));

        boolean whatsapp = accountValue(tenant.getMetaPhoneNumberId());
        boolean wabaSet = accountValue(tenant.getMetaWabaId());
        boolean facebook = false;
        boolean facebookLoginOnly = false;
        boolean instagram = false;
        String facebookName = "";
        String instagramName = "";
        String facebookMissing = "";
        String instagramMissing = "";
        String facebookSyncedAt = "";
        String instagramSyncedAt = "";
        for (CompanyChannel channel : channelRepository.findByTenantId(tenant.getId())) {
            if (!channel.hasLogin()) {
                continue;
            }
            if ("facebook".equals(channel.getPlatform())) {
                // A user-token login without a selected Page cannot receive
                // Messenger/comments: not a connected channel yet.
                facebook = accountValue(channel.getPageId());
                facebookLoginOnly = !facebook;
                facebookName = channel.getAccountName() == null ? "" : channel.getAccountName();
                facebookMissing = missingScopes(channel.getGrantedScopes(),
                        new String[] {"pages_messaging", "pages_manage_metadata",
                                "pages_read_engagement"});
                facebookSyncedAt = channel.getSyncedAt() == null ? "" : channel.getSyncedAt().toString();
            } else if ("instagram".equals(channel.getPlatform())) {
                instagram = true;
                instagramName = channel.getAccountName() == null ? "" : channel.getAccountName();
                instagramMissing = missingScopes(channel.getGrantedScopes(),
                        new String[] {"instagram_manage_messages", "instagram_manage_comments"});
                instagramSyncedAt = channel.getSyncedAt() == null ? "" : channel.getSyncedAt().toString();
            }
        }
        Map<String, Object> wa = channelView(whatsapp, whatsapp ? tenant.getWhatsappFrom() : "");
        wa.put("phoneNumberIdSet", Boolean.valueOf(whatsapp));
        wa.put("wabaSet", Boolean.valueOf(wabaSet));
        wa.put("wabaIdLast4", wabaSet ? last4(tenant.getMetaWabaId()) : "");
        wa.put("status", !whatsapp ? "not_connected" : wabaSet ? "ready" : "missing_waba");
        Map<String, Object> fb = channelView(facebook, facebookName);
        fb.put("loginOnly", Boolean.valueOf(facebookLoginOnly));
        fb.put("pageSelected", Boolean.valueOf(facebook));
        fb.put("missingScopes", facebookMissing);
        fb.put("syncedAt", facebookSyncedAt);
        fb.put("status", facebook ? (facebookMissing.isEmpty() ? "ready" : "missing_scopes")
                : facebookLoginOnly ? "no_page_selected" : "not_connected");
        Map<String, Object> ig = channelView(instagram, instagramName);
        ig.put("missingScopes", instagramMissing);
        ig.put("syncedAt", instagramSyncedAt);
        ig.put("status", instagram ? (instagramMissing.isEmpty() ? "ready" : "missing_scopes")
                : "not_connected");
        Map<String, Object> channels = new LinkedHashMap<String, Object>();
        channels.put("whatsapp", wa);
        channels.put("facebook", fb);
        channels.put("instagram", ig);
        facts.put("channels", channels);
        facts.put("whatsappConnected", Boolean.valueOf(whatsapp));
        facts.put("wabaSet", Boolean.valueOf(wabaSet));
        facts.put("facebookLoginOnly", Boolean.valueOf(facebookLoginOnly));
        facts.put("facebookScopesMissing", Boolean.valueOf(facebook && !facebookMissing.isEmpty()));
        facts.put("facebookMissingScopes", facebookMissing);
        facts.put("instagramScopesMissing", Boolean.valueOf(instagram && !instagramMissing.isEmpty()));
        facts.put("instagramMissingScopes", instagramMissing);
        facts.put("anyChannel", Boolean.valueOf(whatsapp || facebook || instagram));

        // Real knowledge only: starter-template docs, failed and still-
        // extracting uploads do not make the bot able to answer.
        long realKnowledge = 0;
        long templateKnowledge = 0;
        long failedKnowledge = 0;
        long extractingKnowledge = 0;
        List<KnowledgeDocument> documents = documentRepository.findByTenantId(tenant.getId());
        if (documents == null) {
            documents = new ArrayList<KnowledgeDocument>();
        }
        for (KnowledgeDocument doc : documents) {
            String key = doc.getDocumentKey() == null ? "" : doc.getDocumentKey();
            if (key.startsWith("onboarding-template-")) {
                templateKnowledge++;
            } else if (KnowledgeDocument.FAILED.equals(doc.getStatus())) {
                failedKnowledge++;
            } else if (KnowledgeDocument.EXTRACTING.equals(doc.getStatus())) {
                extractingKnowledge++;
            } else {
                realKnowledge++;
            }
        }
        if (documents.isEmpty() && chunkRepository.countByTenantId(tenant.getId()) > 0) {
            realKnowledge = 1; // legacy chunks stored before documents existed
        }
        facts.put("knowledgeCount", Long.valueOf(realKnowledge));
        facts.put("templateKnowledgeCount", Long.valueOf(templateKnowledge));
        facts.put("failedKnowledgeCount", Long.valueOf(failedKnowledge));
        facts.put("extractingKnowledgeCount", Long.valueOf(extractingKnowledge));
        facts.put("contactCount", Long.valueOf(leadRepository.countByTenantId(tenant.getId())));
        facts.put("optedInCount", Long.valueOf(leadRepository.countByTenantIdAndWaOptInTrue(tenant.getId())));

        int services = 0;
        for (BookingServiceItem service : serviceRepository.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (service.isActive()) {
                services++;
            }
        }
        int openDays = 0;
        int restDays = 0;
        for (WorkingHours hours : hoursRepository.findByTenantIdOrderByDayOfWeekAsc(tenant.getId())) {
            if (hours.getResourceId() == null && !hours.isClosed()) {
                openDays++;
                if (accountValue(hours.getBreakStartTime()) && accountValue(hours.getBreakEndTime())) {
                    restDays++;
                }
            }
        }
        boolean calendarEnabled = Boolean.TRUE.equals(tenant.getCalendarEnabled());
        List<String> calendarMissing = new ArrayList<String>();
        if (!calendarEnabled) {
            calendarMissing.add("disabled");
        }
        if (services == 0) {
            calendarMissing.add("services");
        }
        if (openDays == 0) {
            calendarMissing.add("hours");
        }
        facts.put("calendarEnabled", Boolean.valueOf(calendarEnabled));
        facts.put("serviceCount", Integer.valueOf(services));
        facts.put("openDays", Integer.valueOf(openDays));
        facts.put("restDays", Integer.valueOf(restDays));
        facts.put("calendarReady", Boolean.valueOf(calendarMissing.isEmpty()));
        facts.put("calendarMissing", join(calendarMissing, ","));
        boolean googleConnected = accountValue(tenant.getGcalRefreshToken())
                || accountValue(tenant.getGoogleRefreshToken());
        // Sanitized for the UI: legacy rows may hold raw Google error JSON
        // (invalid_grant with <EOL> markers) — that must never be displayed.
        String googleError = GoogleCalendarService.friendlySyncError(tenant.getGcalSyncError());
        boolean googleNeedsReconnect = accountValue(tenant.getGcalRefreshToken())
                && GoogleCalendarService.isReconnectError(tenant.getGcalSyncError());
        facts.put("googleConnected", Boolean.valueOf(googleConnected));
        facts.put("googleNeedsReconnect", Boolean.valueOf(googleNeedsReconnect));
        facts.put("googleEmail", tenant.getGcalEmail() == null ? "" : tenant.getGcalEmail());
        facts.put("googleCalendarIdSet", Boolean.valueOf(accountValue(tenant.getGcalCalendarId())));
        facts.put("googleLastSyncAt", tenant.getGcalLastSyncAt() == null
                ? "" : tenant.getGcalLastSyncAt().toString());
        facts.put("googleSyncError", Boolean.valueOf(googleConnected
                && googleError != null && !googleError.trim().isEmpty()));
        facts.put("googleSyncErrorMessage", googleError == null ? "" : googleError.trim());
        facts.put("autoConfirm", Boolean.valueOf(tenant.isBookingAutoConfirm()));
        facts.put("promoCount", Integer.valueOf(
                promotionRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId()).size()));

        // Billing / Stripe: subscription state from the tenant row, Stripe
        // readiness from server config + synced MYR prices. Secrets never leave.
        boolean mockPayment = appProperties != null && appProperties.getMockPayment().isEnabled();
        boolean stripeConfigured = paymentProperties != null
                && accountValue(paymentProperties.getStripe().getSecretKey());
        boolean stripeMyrConfigured = false;
        if (stripePriceSyncService != null) {
            try {
                stripeMyrConfigured = stripePriceSyncService.isFullyConfigured();
            } catch (RuntimeException ex) {
                stripeMyrConfigured = false;
            }
        } else if (paymentProperties != null) {
            PaymentProperties.Stripe stripe = paymentProperties.getStripe();
            stripeMyrConfigured = isPriceId(stripe.getPriceSproutMonthlyMyr())
                    && isPriceId(stripe.getPriceSproutYearlyMyr())
                    && isPriceId(stripe.getPriceGroveMonthlyMyr())
                    && isPriceId(stripe.getPriceGroveYearlyMyr());
        }
        Map<String, Object> billing = new LinkedHashMap<String, Object>();
        billing.put("plan", tenant.getSubscriptionPlan() == null ? "" : tenant.getSubscriptionPlan().name());
        billing.put("colony", tenant.getColony());
        billing.put("status", tenant.getSubscriptionStatus() == null
                ? "" : tenant.getSubscriptionStatus().name());
        billing.put("active", Boolean.valueOf(tenant.hasActiveSubscription()));
        billing.put("endsAt", tenant.getSubscriptionEndsAt() == null
                ? "" : tenant.getSubscriptionEndsAt().toString());
        billing.put("cancelAtPeriodEnd", Boolean.valueOf(tenant.isSubscriptionCancelAtPeriodEnd()));
        billing.put("pendingColony", tenant.getPendingColony() == null ? "" : tenant.getPendingColony());
        billing.put("currency", tenant.getBillingCurrency() == null ? "MYR" : tenant.getBillingCurrency());
        billing.put("interval", tenant.getBillingInterval() == null ? "month" : tenant.getBillingInterval());
        billing.put("stripeCustomerSet", Boolean.valueOf(accountValue(tenant.getStripeCustomerId())));
        billing.put("stripeSubscriptionSet", Boolean.valueOf(accountValue(tenant.getStripeSubscriptionId())));
        billing.put("stripeConfigured", Boolean.valueOf(stripeConfigured));
        billing.put("stripeMyrConfigured", Boolean.valueOf(stripeMyrConfigured));
        billing.put("mockPayment", Boolean.valueOf(mockPayment));
        facts.put("billing", billing);
        facts.put("billingActive", Boolean.valueOf(tenant.hasActiveSubscription()));
        facts.put("billingStatus", billing.get("status"));
        facts.put("stripeConfigured", Boolean.valueOf(stripeConfigured));
        facts.put("stripeMyrConfigured", Boolean.valueOf(stripeMyrConfigured));
        facts.put("mockPayment", Boolean.valueOf(mockPayment));
        return facts;
    }

    /** Scopes known missing; unknown (never recorded) is not reported missing. */
    static String missingScopes(String grantedScopes, String[] needed) {
        if (grantedScopes == null || grantedScopes.trim().isEmpty()) {
            return "";
        }
        String granted = "," + grantedScopes.replace(" ", "") + ",";
        List<String> missing = new ArrayList<String>();
        for (String scope : needed) {
            if (!granted.contains("," + scope + ",")) {
                missing.add(scope);
            }
        }
        return join(missing, ",");
    }

    private static boolean isPriceId(String value) {
        return value != null && value.trim().startsWith("price_") && value.trim().length() > 10;
    }

    private static String last4(String value) {
        String trimmed = value == null ? "" : value.trim();
        return trimmed.length() <= 4 ? trimmed : trimmed.substring(trimmed.length() - 4);
    }

    /**
     * Sample/demo preview: generated in memory from the industry template,
     * clearly labelled sample, and never persisted — it cannot pollute CRM,
     * knowledge, bookings or the health score.
     */
    public Map<String, Object> demoPreview(Tenant tenant) {
        IndustryTemplates.Template template = IndustryTemplates.forIndustry(tenant.getIndustryTemplate());
        String business = tenant.getName() == null || tenant.getName().trim().isEmpty()
                ? "Your business" : tenant.getName().trim();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("sample", Boolean.TRUE);
        out.put("persisted", Boolean.FALSE);
        out.put("industry", tenant.getIndustryTemplate());
        out.put("businessName", business);
        List<Map<String, Object>> knowledge = new ArrayList<Map<String, Object>>();
        knowledge.add(sampleRow("title", template.knowledgeTitle, "detail", template.knowledgeContent));
        knowledge.add(sampleRow("title", "Opening hours (sample)",
                "detail", "Mon-Sat 10:00-18:00. Replace with your real hours in Train the bot."));
        out.put("knowledge", knowledge);
        List<Map<String, Object>> contacts = new ArrayList<Map<String, Object>>();
        contacts.add(sampleRow("name", "Sample Customer A", "detail", "WhatsApp · opted in (sample)"));
        contacts.add(sampleRow("name", "Sample Customer B", "detail", "Facebook · new lead (sample)"));
        out.put("contacts", contacts);
        List<Map<String, Object>> conversation = new ArrayList<Map<String, Object>>();
        conversation.add(sampleRow("from", "customer",
                "text", "Hi, what are your opening hours and can I book this Saturday?"));
        conversation.add(sampleRow("from", "bot",
                "text", "Hi! " + business + " is open Mon-Sat 10:00-18:00 (sample hours). "
                        + "I can take your preferred Saturday time and the team will confirm it — "
                        + "a slot is only confirmed after the team confirms."));
        out.put("conversation", conversation);
        Map<String, Object> booking = new LinkedHashMap<String, Object>();
        booking.put("sample", Boolean.TRUE);
        booking.put("status", "SENT_TO_RECEPTIONIST");
        booking.put("detail", "Sample booking request waiting for team confirmation — never auto-confirmed.");
        out.put("booking", booking);
        Map<String, Object> promo = new LinkedHashMap<String, Object>();
        promo.put("title", template.promoTitle);
        promo.put("detail", template.promoDetails);
        promo.put("active", Boolean.FALSE);
        out.put("promo", promo);
        return out;
    }

    private static Map<String, Object> sampleRow(String k1, String v1, String k2, String v2) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("sample", Boolean.TRUE);
        row.put(k1, v1);
        row.put(k2, v2);
        return row;
    }

    private Map<String, Object> view(Tenant tenant, Map<String, Object> seeded) {
        Map<String, Object> facts = facts(tenant);
        Set<Integer> done = parseSteps(tenant.getOnboardingDoneSteps());
        Set<Integer> skipped = parseSteps(tenant.getOnboardingSkippedSteps());
        // Steps already satisfied by real setup count as done on resume,
        // so an existing business is not sent back through finished work.
        if (Boolean.TRUE.equals(facts.get("anyChannel"))) {
            done.add(Integer.valueOf(2));
        }
        if (((Number) facts.get("knowledgeCount")).longValue() > 0) {
            done.add(Integer.valueOf(3));
        }
        if (((Number) facts.get("contactCount")).longValue() > 0) {
            done.add(Integer.valueOf(4));
        }
        if (Boolean.TRUE.equals(facts.get("calendarReady"))) {
            done.add(Integer.valueOf(5));
        }
        if (tenant.getOnboardingCompletedAt() != null) {
            done.add(Integer.valueOf(6));
        }
        skipped.removeAll(done);
        int current = tenant.getOnboardingStep() == null ? 1 : tenant.getOnboardingStep().intValue();
        if (current < 1 || current > TOTAL_STEPS) {
            current = 1;
        }
        int settled = 0;
        int resumeStep = TOTAL_STEPS;
        for (int step = 1; step <= TOTAL_STEPS; step++) {
            if (done.contains(Integer.valueOf(step)) || skipped.contains(Integer.valueOf(step))) {
                settled++;
            } else if (resumeStep == TOTAL_STEPS) {
                resumeStep = step;
            }
        }
        Map<String, Object> health = health(tenant, facts);
        Map<String, Object> profile = new LinkedHashMap<String, Object>();
        profile.put("name", tenant.getName());
        profile.put("industry", tenant.getIndustryTemplate());
        profile.put("description", tenant.getBusinessDescription());
        profile.put("address", tenant.getBusinessAddress());
        profile.put("phone", tenant.getBusinessPhone());
        profile.put("website", tenant.getBusinessWebsite());
        profile.put("locale", tenant.getLocale());
        profile.put("businessType", CatalogService.typeOf(tenant));
        profile.put("persona", tenant.getPersonaPrompt());

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("company", tenant.getCode());
        out.put("currentStep", Integer.valueOf(current));
        out.put("totalSteps", Integer.valueOf(TOTAL_STEPS));
        out.put("doneSteps", new ArrayList<Integer>(done));
        out.put("skippedSteps", new ArrayList<Integer>(skipped));
        // Skipped is not complete: progress counts done steps only.
        out.put("progressPercent", Integer.valueOf(done.size() * 100 / TOTAL_STEPS));
        out.put("settledPercent", Integer.valueOf(settled * 100 / TOTAL_STEPS));
        out.put("completionPercent", health.get("completionPercent"));
        out.put("resumeStep", Integer.valueOf(
                tenant.getOnboardingCompletedAt() != null ? TOTAL_STEPS : resumeStep));
        out.put("nextAction", health.get("nextAction"));
        out.put("completed", Boolean.valueOf(tenant.getOnboardingCompletedAt() != null));
        out.put("completedAt", tenant.getOnboardingCompletedAt() == null
                ? null : tenant.getOnboardingCompletedAt().toString());
        out.put("testedAt", tenant.getOnboardingTestedAt() == null
                ? null : tenant.getOnboardingTestedAt().toString());
        out.put("profile", profile);
        out.putAll(facts);
        out.put("checklist", checklist(tenant, facts));
        out.put("health", health);
        if (seeded != null) {
            out.put("seeded", seeded);
        }
        return out;
    }

    /**
     * 15-minute go-live checklist, derived from real tenant data only (never
     * the saved step flags): connect a channel, import real knowledge/prices,
     * booking hours/rest ready, test DM/bot, go live. Each row names the one
     * page that controls it, so the UI links there instead of duplicating
     * settings. Starter-template knowledge does not count as imported.
     */
    static List<Map<String, Object>> checklist(Tenant tenant, Map<String, Object> facts) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        rows.add(checklistRow("channels", Boolean.TRUE.equals(facts.get("anyChannel")), 2, "dashboard"));
        rows.add(checklistRow("knowledge",
                ((Number) facts.get("knowledgeCount")).longValue() > 0, 3, "knowledge"));
        rows.add(checklistRow("booking", Boolean.TRUE.equals(facts.get("calendarReady")), 5, "calendar"));
        rows.add(checklistRow("testDm", tenant.getOnboardingTestedAt() != null, 6, "chatbot"));
        rows.add(checklistRow("goLive", tenant.getOnboardingCompletedAt() != null, 6, "onboarding"));
        return rows;
    }

    private static Map<String, Object> checklistRow(String code, boolean done, int step, String fixPage) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("code", code);
        row.put("done", Boolean.valueOf(done));
        row.put("step", Integer.valueOf(step));
        row.put("fixPage", fixPage);
        return row;
    }

    private void markDone(Tenant tenant, int step) {
        Set<Integer> done = parseSteps(tenant.getOnboardingDoneSteps());
        done.add(Integer.valueOf(step));
        tenant.setOnboardingDoneSteps(joinSteps(done));
        Set<Integer> skipped = parseSteps(tenant.getOnboardingSkippedSteps());
        if (skipped.remove(Integer.valueOf(step))) {
            tenant.setOnboardingSkippedSteps(joinSteps(skipped));
        }
    }

    private void advanceTo(Tenant tenant, int step) {
        int current = tenant.getOnboardingStep() == null ? 1 : tenant.getOnboardingStep().intValue();
        if (step > current) {
            tenant.setOnboardingStep(Integer.valueOf(step));
        }
    }

    static Set<Integer> parseSteps(String raw) {
        Set<Integer> steps = new LinkedHashSet<Integer>();
        if (raw == null) {
            return steps;
        }
        for (String part : raw.split(",")) {
            String value = part.trim();
            if (value.isEmpty()) {
                continue;
            }
            try {
                int step = Integer.parseInt(value);
                if (step >= 1 && step <= TOTAL_STEPS) {
                    steps.add(Integer.valueOf(step));
                }
            } catch (NumberFormatException ex) {
                // A corrupt saved step is ignored, never blocks onboarding.
            }
        }
        return steps;
    }

    static String joinSteps(Set<Integer> steps) {
        List<String> parts = new ArrayList<String>();
        for (int step = 1; step <= TOTAL_STEPS; step++) {
            if (steps.contains(Integer.valueOf(step))) {
                parts.add(String.valueOf(step));
            }
        }
        return join(parts, ",");
    }

    /** Malaysian-friendly phone normalisation: 012-345 6789 -> 60123456789. */
    static String normalizePhone(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.startsWith("00")) {
            digits = digits.substring(2);
        }
        if (digits.startsWith("0")) {
            digits = "60" + digits.substring(1);
        }
        if (digits.length() < 9 || digits.length() > 15) {
            return null;
        }
        return digits;
    }

    /** Small RFC-4180-style CSV reader: quoted fields, embedded commas/newlines. */
    static List<List<String>> parseCsv(String csv) {
        List<List<String>> rows = new ArrayList<List<String>>();
        List<String> row = new ArrayList<String>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < csv.length(); i++) {
            char c = csv.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < csv.length() && csv.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                row.add(field.toString().trim());
                field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(field.toString().trim());
                field.setLength(0);
                rows.add(row);
                row = new ArrayList<String>();
            } else {
                field.append(c);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString().trim());
            rows.add(row);
        }
        return rows;
    }

    private static boolean isHeader(List<String> row) {
        for (String cell : row) {
            String value = cell.trim().toLowerCase();
            if ("phone".equals(value) || "mobile".equals(value) || "whatsapp".equals(value)
                    || "name".equals(value) || "email".equals(value)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Integer> headerColumns(List<String> row) {
        Map<String, Integer> columns = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < row.size(); i++) {
            String value = row.get(i).trim().toLowerCase().replace(' ', '_');
            if ("mobile".equals(value) || "whatsapp".equals(value) || "contact".equals(value)) {
                value = "phone";
            }
            if ("opt-in".equals(value) || "optin".equals(value) || "consent".equals(value)) {
                value = "opt_in";
            }
            columns.put(value, Integer.valueOf(i));
        }
        return columns;
    }

    private static String cell(List<String> row, Map<String, Integer> columns, String key, int fallback) {
        int index = columns != null && columns.containsKey(key) ? columns.get(key).intValue() : fallback;
        return index >= 0 && index < row.size() && row.get(index) != null ? row.get(index).trim() : "";
    }

    private static boolean allBlank(List<String> row) {
        for (String cell : row) {
            if (cell != null && !cell.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static Map<String, Object> channelView(boolean connected, String accountName) {
        Map<String, Object> view = new LinkedHashMap<String, Object>();
        view.put("connected", Boolean.valueOf(connected));
        view.put("accountName", accountName == null ? "" : accountName);
        return view;
    }

    private static boolean accountValue(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return trimmed.length() > 0 && !"changeme".equalsIgnoreCase(trimmed);
    }

    private static String text(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) {
            return "";
        }
        return String.valueOf(body.get(key)).trim();
    }

    private static String emptyToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private static String join(List<String> parts, String separator) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (out.length() > 0) {
                out.append(separator);
            }
            out.append(part);
        }
        return out.toString();
    }
}
