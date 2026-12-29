package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LoyaltyCard;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WaCampaign;
import com.clinicbot.domain.WaCampaignRecipient;
import com.clinicbot.domain.WaTemplate;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.LoyaltyCardRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaCampaignRecipientRepository;
import com.clinicbot.repository.WaCampaignRepository;
import com.clinicbot.repository.WaTemplateRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * WhatsApp Campaigns: broadcast an approved template (optionally carrying a
 * linked promo event) to an opted-in CRM segment.
 *
 * Safeguards: only explicit opt-in (Lead.waOptIn == true) ever receives a
 * campaign, re-checked per recipient at send time; STOP keywords opt out
 * instantly; one recipient row per (campaign, number) and a client request id
 * per campaign stop double-sends; only Meta-APPROVED templates can send.
 * Replies still go through the normal bot flow, so booking stays
 * team-confirm-first — a campaign never confirms an appointment.
 */
@Service
public class CampaignService {

    private static final Logger log = LoggerFactory.getLogger(CampaignService.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final WaCampaignRepository campaignRepo;
    private final WaCampaignRecipientRepository recipientRepo;
    private final WaTemplateRepository templateRepo;
    private final LeadRepository leadRepo;
    private final PromotionRepository promotionRepo;
    private final TenantRepository tenantRepo;
    private final BookingRequestRepository bookingRepo;
    private final LoyaltyCardRepository loyaltyRepo;
    private final MetaWhatsAppService meta;

    public CampaignService(WaCampaignRepository campaignRepo,
                           WaCampaignRecipientRepository recipientRepo,
                           WaTemplateRepository templateRepo,
                           LeadRepository leadRepo,
                           PromotionRepository promotionRepo,
                           TenantRepository tenantRepo,
                           BookingRequestRepository bookingRepo,
                           LoyaltyCardRepository loyaltyRepo,
                           MetaWhatsAppService meta) {
        this.campaignRepo = campaignRepo;
        this.recipientRepo = recipientRepo;
        this.templateRepo = templateRepo;
        this.leadRepo = leadRepo;
        this.promotionRepo = promotionRepo;
        this.tenantRepo = tenantRepo;
        this.bookingRepo = bookingRepo;
        this.loyaltyRepo = loyaltyRepo;
        this.meta = meta;
    }

    // ---------- audience ----------

    /** Usable WhatsApp number for a lead, or null (FB/IG ids are not phones). */
    static String phoneFor(Lead lead) {
        String wa = lead.getWaUser() == null ? "" : lead.getWaUser().trim();
        if (ChannelRouting.isPhoneLike(wa)) {
            return wa.startsWith("+") ? wa.substring(1) : wa;
        }
        String phone = lead.getPhone() == null ? "" : lead.getPhone().replaceAll("[^0-9]", "");
        if (phone.startsWith("0") && phone.length() >= 9) {
            phone = "60" + phone.substring(1);
        }
        return ChannelRouting.isPhoneLike(phone) ? phone : null;
    }

    static boolean matchesSegment(Lead lead, Map<String, Object> segment) {
        if (segment == null) {
            return true;
        }
        String channel = text(segment.get("channel"), "any");
        if (!"any".equals(channel)) {
            String resolved = ChannelRouting.resolve(lead, lead.getWaUser());
            if (!channel.equals(resolved)) {
                return false;
            }
        }
        String stage = text(segment.get("stage"), "any");
        if (!"any".equals(stage) && (lead.getStatus() == null || !stage.equals(lead.getStatus().name()))) {
            return false;
        }
        String tag = text(segment.get("tag"), "");
        if (!tag.isEmpty()) {
            String tags = lead.getCrmTags() == null ? "" : lead.getCrmTags().toLowerCase();
            if (!tags.contains(tag.toLowerCase())) {
                return false;
            }
        }
        String converted = text(segment.get("converted"), "any");
        if ("yes".equals(converted) && !lead.isConverted()) {
            return false;
        }
        if ("no".equals(converted) && lead.isConverted()) {
            return false;
        }
        if ("yes".equals(text(segment.get("stamp"), "any"))
                && (lead.getLoyaltyStamps() == null || lead.getLoyaltyStamps() <= 0)) {
            return false;
        }
        String optIn = text(segment.get("optIn"), "opted_in");
        if ("opted_in".equals(optIn) && !Boolean.TRUE.equals(lead.getWaOptIn())) {
            return false;
        }
        if ("opted_out".equals(optIn) && !Boolean.FALSE.equals(lead.getWaOptIn())) {
            return false;
        }
        if ("unknown".equals(optIn) && lead.getWaOptIn() != null) {
            return false;
        }
        return true;
    }

    /** Segment match ignoring opt-in, so preview can count who gets excluded. */
    private static Map<String, Object> withoutOptIn(Map<String, Object> segment) {
        Map<String, Object> copy = new LinkedHashMap<String, Object>();
        if (segment != null) {
            copy.putAll(segment);
        }
        copy.put("optIn", "any");
        return copy;
    }

    public static class Audience {
        public final List<Lead> eligible = new ArrayList<Lead>();
        public int matched;
        public int excludedOptOut;
        public int excludedUnknown;
        public int excludedNoPhone;
        public int excludedDuplicate;
    }

    /** Eligible = segment match + explicit opt-in + usable number + first of duplicates. */
    public Audience resolveAudience(Tenant tenant, Map<String, Object> segment) {
        Audience out = new Audience();
        Map<String, Object> base = withoutOptIn(segment);
        Set<String> seenPhones = new HashSet<String>();
        for (Lead lead : leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (!matchesSegment(lead, base)) {
                continue;
            }
            out.matched++;
            if (Boolean.FALSE.equals(lead.getWaOptIn())) {
                out.excludedOptOut++;
                continue;
            }
            if (!Boolean.TRUE.equals(lead.getWaOptIn())) {
                out.excludedUnknown++;
                continue;
            }
            String phone = phoneFor(lead);
            if (phone == null) {
                out.excludedNoPhone++;
                continue;
            }
            if (!seenPhones.add(phone)) {
                out.excludedDuplicate++;
                continue;
            }
            out.eligible.add(lead);
        }
        return out;
    }

    public List<Lead> audienceList(Tenant tenant, Map<String, Object> segment) {
        List<Lead> out = new ArrayList<Lead>();
        for (Lead lead : leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (matchesSegment(lead, segment)) {
                out.add(lead);
            }
        }
        return out;
    }

    /** Preset segment counts for the builder chips (eligible recipients only). */
    public Map<String, Object> presetCounts(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("allOptedIn", resolveAudience(tenant, seg()).eligible.size());
        Map<String, Object> past = seg();
        past.put("converted", "yes");
        out.put("pastCustomers", resolveAudience(tenant, past).eligible.size());
        Map<String, Object> noBooking = seg();
        noBooking.put("converted", "no");
        out.put("leadsNoBooking", resolveAudience(tenant, noBooking).eligible.size());
        Map<String, Object> stamp = seg();
        stamp.put("stamp", "yes");
        out.put("stampMembers", resolveAudience(tenant, stamp).eligible.size());
        int optedIn = 0;
        int optedOut = 0;
        int unknown = 0;
        for (Lead lead : leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (Boolean.TRUE.equals(lead.getWaOptIn())) {
                optedIn++;
            } else if (Boolean.FALSE.equals(lead.getWaOptIn())) {
                optedOut++;
            } else {
                unknown++;
            }
        }
        out.put("optedIn", optedIn);
        out.put("optedOut", optedOut);
        out.put("optInUnknown", unknown);
        return out;
    }

    private static Map<String, Object> seg() {
        Map<String, Object> segment = new LinkedHashMap<String, Object>();
        segment.put("optIn", "opted_in");
        return segment;
    }

    // ---------- opt-in / opt-out ----------

    @Transactional
    public Lead setOptIn(Tenant tenant, Long leadId, boolean optIn, String source) {
        Lead lead = leadRepo.findById(leadId).orElse(null);
        if (lead == null || !tenant.getId().equals(lead.getTenantId())) {
            throw new IllegalArgumentException("Contact not found.");
        }
        applyOptIn(lead, optIn, source);
        return leadRepo.save(lead);
    }

    @Transactional
    public int setOptInBulk(Tenant tenant, List<Long> leadIds, Map<String, Object> segment,
                            boolean optIn, String source) {
        Set<Long> ids = new HashSet<Long>();
        if (leadIds != null) {
            ids.addAll(leadIds);
        }
        int changed = 0;
        for (Lead lead : leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            boolean targeted = ids.contains(lead.getId())
                    || (segment != null && matchesSegment(lead, withoutOptIn(segment)));
            if (!targeted) {
                continue;
            }
            if (!Boolean.valueOf(optIn).equals(lead.getWaOptIn())) {
                applyOptIn(lead, optIn, source);
                leadRepo.save(lead);
                changed++;
            }
        }
        return changed;
    }

    private static void applyOptIn(Lead lead, boolean optIn, String source) {
        lead.setWaOptIn(optIn);
        lead.setWaOptInAt(Instant.now());
        lead.setWaOptInSource(source);
    }

    private static final Set<String> STOP_WORDS = new HashSet<String>(java.util.Arrays.asList(
            "stop", "unsubscribe", "opt out", "optout", "berhenti", "henti", "停止", "退订", "取消订阅"));
    private static final Set<String> START_WORDS = new HashSet<String>(java.util.Arrays.asList(
            "start", "subscribe", "opt in", "optin", "join", "mula", "langgan", "订阅", "开始"));

    /** "STOP" / "START" style keyword, or null. Whole message only, never a sentence. */
    static Boolean optKeyword(String text) {
        if (text == null) {
            return null;
        }
        String word = text.trim().toLowerCase().replaceAll("[.!。]+$", "").trim();
        if (STOP_WORDS.contains(word)) {
            return Boolean.FALSE;
        }
        if (START_WORDS.contains(word)) {
            return Boolean.TRUE;
        }
        return null;
    }

    /**
     * Handles an inbound STOP/START. Returns the confirmation to send back, or
     * null when the message is not an opt keyword (normal bot flow continues).
     */
    @Transactional
    public String handleOptKeyword(Tenant tenant, String waUser, String text) {
        Boolean optIn = optKeyword(text);
        if (optIn == null) {
            return null;
        }
        Lead lead = leadRepo.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        if (lead != null) {
            applyOptIn(lead, optIn, "keyword");
            leadRepo.save(lead);
        }
        return optIn
                ? "You're subscribed. You'll receive our offers and updates here. Reply STOP anytime to opt out."
                : "You're unsubscribed and won't receive campaign messages. Reply START to subscribe again.";
    }

    // ---------- templates ----------

    public String wabaId(Tenant tenant) {
        if (tenant.getMetaWabaId() != null && !tenant.getMetaWabaId().trim().isEmpty()) {
            return tenant.getMetaWabaId().trim();
        }
        return meta.fallbackWabaId();
    }

    public static final String REMINDER_TEMPLATE_NAME = "appointment_reminder";
    public static final String REMINDER_TEMPLATE_BODY =
            "Reminder: your appointment is {{1}}. See you then.";

    /** Outcome of ensuring the reminder template; message is bubble-ready. */
    public static class ReminderTemplateResult {
        public final WaTemplate template; // null when none usable/known
        public final String status;       // APPROVED/PENDING/REJECTED/PAUSED/FAILED...
        public final String message;
        ReminderTemplateResult(WaTemplate template, String status, String message) {
            this.template = template; this.status = status; this.message = message;
        }
        public boolean approved() { return template != null && template.isApproved(); }
    }

    /**
     * Idempotently ensures the appointment reminder UTILITY template exists:
     * syncs from Meta first (it may already be approved), reuses APPROVED,
     * leaves PENDING alone (no duplicate submit), never auto-resubmits
     * REJECTED/PAUSED/DISABLED (Meta name cooldown), and submits a fresh
     * template when missing or only a LOCAL_DRAFT. Approval is Meta's call.
     */
    @Transactional
    public ReminderTemplateResult ensureReminderTemplate(Tenant tenant, String name) {
        return ensureReminderTemplate(tenant, name, false);
    }

    private ReminderTemplateResult ensureReminderTemplate(Tenant tenant, String name, boolean alreadySynced) {
        String templateName = name == null || name.trim().isEmpty()
                ? REMINDER_TEMPLATE_NAME : name.trim().toLowerCase();
        String syncError = null;
        try {
            if (!alreadySynced) {
                syncFromMeta(tenant);
            }
        } catch (RuntimeException ex) {
            syncError = ex.getMessage();
            log.warn("Reminder template sync failed tenant={}: {}", tenant.getCode(), syncError);
        }
        WaTemplate existing = null;
        for (WaTemplate t : templateRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (templateName.equalsIgnoreCase(String.valueOf(t.getName()))) {
                if (t.isApproved()) {
                    return new ReminderTemplateResult(t, WaTemplate.APPROVED, null);
                }
                if ("en".equalsIgnoreCase(String.valueOf(t.getLanguage())) || existing == null) {
                    existing = t;
                }
            }
        }
        if (existing != null) {
            String status = String.valueOf(existing.getStatus()).toUpperCase();
            if (WaTemplate.PENDING.equals(status)) {
                return new ReminderTemplateResult(existing, status,
                        "reminder template \"" + templateName + "\" is PENDING Meta approval; "
                        + "it will send automatically once approved.");
            }
            if (WaTemplate.REJECTED.equals(status) || WaTemplate.PAUSED.equals(status)
                    || WaTemplate.DISABLED.equals(status)) {
                String reason = existing.getRejectionReason();
                return new ReminderTemplateResult(existing, status,
                        "reminder template \"" + templateName + "\" is " + status + " at Meta"
                        + (reason == null || reason.trim().isEmpty() ? "" : " (" + reason.trim() + ")")
                        + "; fix it in WhatsApp Campaigns / Meta Business Suite — it is not auto-resubmitted.");
            }
            if (!WaTemplate.LOCAL_DRAFT.equals(status)) {
                return new ReminderTemplateResult(existing, status,
                        "reminder template \"" + templateName + "\" status is " + status
                        + " at Meta; it cannot send until APPROVED.");
            }
        }
        // Missing or LOCAL_DRAFT: submit to Meta now.
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("name", templateName);
        body.put("language", "en");
        body.put("category", "UTILITY");
        body.put("bodyText", REMINDER_TEMPLATE_BODY);
        try {
            Map<String, Object> out = createTemplate(tenant, body);
            WaTemplate created = templateRepo
                    .findByTenantIdAndNameAndLanguage(tenant.getId(), templateName, "en")
                    .orElse(existing);
            String status = created == null ? "FAILED" : String.valueOf(created.getStatus()).toUpperCase();
            if (WaTemplate.PENDING.equals(status)) {
                return new ReminderTemplateResult(created, status,
                        "reminder template \"" + templateName + "\" was submitted to Meta and is "
                        + "PENDING approval; it will send automatically once approved.");
            }
            Object note = out.get("note");
            return new ReminderTemplateResult(created, status,
                    "reminder template \"" + templateName + "\" could not be submitted to Meta"
                    + (note == null ? "" : ": " + note)
                    + (syncError == null ? "" : " (sync: " + syncError + ")"));
        } catch (RuntimeException ex) {
            return new ReminderTemplateResult(existing, "FAILED",
                    "reminder template \"" + templateName + "\" could not be submitted to Meta: "
                    + ex.getMessage());
        }
    }

    /** Pulls templates + approval status from Meta, then ensures the reminder template. */
    @Transactional
    public int syncTemplates(Tenant tenant) {
        int count = syncFromMeta(tenant);
        try {
            ensureReminderTemplate(tenant, REMINDER_TEMPLATE_NAME, true);
        } catch (RuntimeException ex) {
            // Sync itself succeeded; reminder ensure retries on next sync/reminder.
            log.warn("Reminder template ensure after sync failed tenant={}: {}",
                    tenant.getCode(), ex.getMessage());
        }
        return count;
    }

    @Transactional
    int syncFromMeta(Tenant tenant) {
        JsonNode data = meta.listTemplates(tenant, wabaId(tenant));
        int count = 0;
        if (data != null && data.isArray()) {
            for (JsonNode node : data) {
                String name = node.path("name").asText("");
                String language = node.path("language").asText("en");
                if (name.isEmpty()) {
                    continue;
                }
                WaTemplate template = templateRepo
                        .findByTenantIdAndNameAndLanguage(tenant.getId(), name, language)
                        .orElseGet(WaTemplate::new);
                template.setTenantId(tenant.getId());
                template.setName(name);
                template.setLanguage(language);
                template.setCategory(node.path("category").asText("MARKETING").toUpperCase());
                template.setStatus(normalizeStatus(node.path("status").asText("")));
                template.setMetaTemplateId(node.path("id").asText(null));
                template.setRejectionReason(node.path("rejected_reason").asText(null));
                applyComponents(template, node.path("components"));
                template.setSyncedAt(Instant.now());
                template.setUpdatedAt(Instant.now());
                templateRepo.save(template);
                count++;
            }
        }
        return count;
    }

    static String normalizeStatus(String status) {
        String s = status == null ? "" : status.trim().toUpperCase();
        if ("APPROVED".equals(s) || "PENDING".equals(s) || "REJECTED".equals(s)
                || "PAUSED".equals(s) || "DISABLED".equals(s)) {
            return s;
        }
        if ("IN_APPEAL".equals(s) || "PENDING_DELETION".equals(s)) {
            return WaTemplate.PENDING;
        }
        return s.isEmpty() ? WaTemplate.PENDING : s;
    }

    private static void applyComponents(WaTemplate template, JsonNode components) {
        if (components == null || !components.isArray()) {
            return;
        }
        StringBuilder buttons = new StringBuilder();
        for (JsonNode component : components) {
            String type = component.path("type").asText("").toUpperCase();
            if ("HEADER".equals(type)) {
                template.setHeaderText(component.path("text").asText(null));
            } else if ("BODY".equals(type)) {
                template.setBodyText(component.path("text").asText(null));
            } else if ("FOOTER".equals(type)) {
                template.setFooterText(component.path("text").asText(null));
            } else if ("BUTTONS".equals(type)) {
                for (JsonNode button : component.path("buttons")) {
                    String label = button.path("text").asText("");
                    if (!label.isEmpty()) {
                        if (buttons.length() > 0) {
                            buttons.append('\n');
                        }
                        buttons.append(label);
                    }
                }
            }
        }
        template.setButtons(buttons.length() == 0 ? null : buttons.toString());
    }

    /**
     * Saves a template locally and submits it to Meta when a WABA id exists.
     * The note explains when it is local-only; approval stays Meta's decision.
     */
    @Transactional
    public Map<String, Object> createTemplate(Tenant tenant, Map<String, Object> body) {
        String name = text(body.get("name"), "").trim().toLowerCase().replaceAll("[^a-z0-9_]", "_");
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Template name is required (lowercase letters, numbers, underscores).");
        }
        String language = text(body.get("language"), "en");
        String category = text(body.get("category"), "MARKETING").toUpperCase();
        String bodyText = text(body.get("bodyText"), "");
        if (bodyText.trim().isEmpty()) {
            throw new IllegalArgumentException("Template body is required.");
        }
        List<String> buttons = stringList(body.get("buttons"));
        WaTemplate template = templateRepo
                .findByTenantIdAndNameAndLanguage(tenant.getId(), name, language)
                .orElseGet(WaTemplate::new);
        if (template.getId() != null && template.isApproved()) {
            throw new IllegalArgumentException("An approved template with this name and language already exists. Use a new name.");
        }
        template.setTenantId(tenant.getId());
        template.setName(name);
        template.setLanguage(language);
        template.setCategory(category);
        template.setHeaderText(emptyToNull(text(body.get("headerText"), "")));
        template.setBodyText(bodyText);
        template.setFooterText(emptyToNull(text(body.get("footerText"), "")));
        template.setButtons(buttons.isEmpty() ? null : join(buttons, "\n"));
        template.setStatus(WaTemplate.LOCAL_DRAFT);
        template.setUpdatedAt(Instant.now());
        template = templateRepo.save(template);

        String note = null;
        try {
            String metaId = meta.createTemplate(tenant, wabaId(tenant), name, language, category, bodyText, buttons);
            template.setMetaTemplateId(emptyToNull(metaId));
            template.setStatus(WaTemplate.PENDING);
            template.setSyncedAt(Instant.now());
            template = templateRepo.save(template);
            note = "Submitted to Meta for approval. It can only be broadcast once Meta approves it.";
        } catch (IllegalStateException e) {
            note = e.getMessage();
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("template", templateView(template));
        out.put("note", note);
        return out;
    }

    // ---------- campaigns ----------

    public Map<String, Object> preview(Tenant tenant, Map<String, Object> segment, Long templateId) {
        Audience audience = resolveAudience(tenant, segment);
        WaTemplate template = templateId == null ? null
                : templateRepo.findByIdAndTenantId(templateId, tenant.getId()).orElse(null);
        double rate = meta.rateRm(template == null ? "MARKETING" : template.getCategory());
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("matched", audience.matched);
        out.put("recipients", audience.eligible.size());
        out.put("excludedOptOut", audience.excludedOptOut);
        out.put("excludedUnknown", audience.excludedUnknown);
        out.put("excludedNoPhone", audience.excludedNoPhone);
        out.put("excludedDuplicate", audience.excludedDuplicate);
        out.put("category", template == null ? "MARKETING" : template.getCategory());
        out.put("rateRm", round2(rate));
        out.put("estimatedCostRm", round2(rate * audience.eligible.size()));
        out.put("templateApproved", template != null && template.isApproved());
        out.put("duplicateWarning", duplicateWarning(tenant, template));
        return out;
    }

    /** Same template broadcast recently — shown in the confirm pop-out. */
    private String duplicateWarning(Tenant tenant, WaTemplate template) {
        if (template == null) {
            return null;
        }
        Instant since = Instant.now().minus(7, ChronoUnit.DAYS);
        List<WaCampaign> recent = campaignRepo
                .findByTenantIdAndTemplateNameAndSentAtAfter(tenant.getId(), template.getName(), since);
        if (recent.isEmpty()) {
            return null;
        }
        return "Template \"" + template.getName() + "\" was already broadcast "
                + recent.size() + " time(s) in the last 7 days (latest: \"" + recent.get(0).getName() + "\").";
    }

    @Transactional
    public WaCampaign create(Tenant tenant, Map<String, Object> body) {
        String clientRequestId = emptyToNull(text(body.get("clientRequestId"), ""));
        if (clientRequestId != null) {
            WaCampaign existing = campaignRepo
                    .findByTenantIdAndClientRequestId(tenant.getId(), clientRequestId).orElse(null);
            if (existing != null) {
                return existing;
            }
        }
        Long templateId = longOrNull(body.get("templateId"));
        WaTemplate template = templateId == null ? null
                : templateRepo.findByIdAndTenantId(templateId, tenant.getId()).orElse(null);
        if (template == null) {
            throw new IllegalArgumentException("Pick a WhatsApp template first.");
        }
        Long promotionId = longOrNull(body.get("promotionId"));
        Promotion promo = null;
        if (promotionId != null) {
            promo = promotionRepo.findByIdAndTenantId(promotionId, tenant.getId()).orElse(null);
            if (promo == null) {
                throw new IllegalArgumentException("Linked promo event not found.");
            }
        }
        String mode = text(body.get("mode"), "draft");
        boolean sending = "now".equals(mode) || "schedule".equals(mode);
        if (sending && !template.isApproved()) {
            throw new IllegalArgumentException("Template \"" + template.getName() + "\" is "
                    + template.getStatus() + ". Only Meta-approved templates can be broadcast.");
        }
        Map<String, Object> segment = mapOrEmpty(body.get("segment"));
        Audience audience = resolveAudience(tenant, segment);
        if (sending && audience.eligible.isEmpty()) {
            throw new IllegalArgumentException("No opted-in recipients match this audience. "
                    + "Mark consent in Audience & opt-in first — campaigns never send without opt-in.");
        }
        WaCampaign campaign = new WaCampaign();
        campaign.setTenantId(tenant.getId());
        String name = text(body.get("name"), "").trim();
        campaign.setName(name.isEmpty()
                ? (promo != null ? promo.getTitle() : template.getName()) : name);
        campaign.setPromotionId(promotionId);
        campaign.setTemplateId(template.getId());
        campaign.setTemplateName(template.getName());
        campaign.setTemplateLanguage(template.getLanguage());
        campaign.setCategory(template.getCategory());
        campaign.setSegmentJson(toJson(segment));
        campaign.setVariablesJson(toJson(stringList(body.get("variables"))));
        campaign.setClientRequestId(clientRequestId);
        campaign.setRecipientCount(audience.eligible.size());
        campaign.setEstimatedCostRm(round2(meta.rateRm(template.getCategory()) * audience.eligible.size()));
        if ("schedule".equals(mode)) {
            Instant at = instantOrNull(body.get("scheduledAt"));
            if (at == null || !at.isAfter(Instant.now())) {
                throw new IllegalArgumentException("Pick a future date and time to schedule this campaign.");
            }
            campaign.setScheduledAt(at);
            campaign.setStatus(WaCampaign.SCHEDULED);
        } else if ("now".equals(mode)) {
            campaign.setStatus(WaCampaign.SENDING);
        } else {
            campaign.setStatus(WaCampaign.DRAFT);
        }
        campaign.setUpdatedAt(Instant.now());
        campaign = campaignRepo.save(campaign);
        if ("now".equals(mode)) {
            dispatchAsync(campaign.getId());
        }
        return campaign;
    }

    /** Send a draft/scheduled campaign now. Status guard stops a double-send. */
    @Transactional
    public WaCampaign sendNow(Tenant tenant, Long campaignId) {
        WaCampaign campaign = requireCampaign(tenant, campaignId);
        if (WaCampaign.SENDING.equals(campaign.getStatus())
                || WaCampaign.SENT.equals(campaign.getStatus())
                || WaCampaign.PARTIAL.equals(campaign.getStatus())) {
            throw new IllegalArgumentException("This campaign was already sent. Duplicate sends are blocked.");
        }
        if (WaCampaign.CANCELLED.equals(campaign.getStatus())) {
            throw new IllegalArgumentException("This campaign was cancelled.");
        }
        WaTemplate template = campaign.getTemplateId() == null ? null
                : templateRepo.findByIdAndTenantId(campaign.getTemplateId(), tenant.getId()).orElse(null);
        if (template == null || !template.isApproved()) {
            throw new IllegalArgumentException("Only Meta-approved templates can be broadcast.");
        }
        campaign.setStatus(WaCampaign.SENDING);
        campaign.setScheduledAt(null);
        campaign.setUpdatedAt(Instant.now());
        campaign = campaignRepo.save(campaign);
        dispatchAsync(campaign.getId());
        return campaign;
    }

    @Transactional
    public WaCampaign cancel(Tenant tenant, Long campaignId) {
        WaCampaign campaign = requireCampaign(tenant, campaignId);
        if (WaCampaign.SENDING.equals(campaign.getStatus())
                || WaCampaign.SENT.equals(campaign.getStatus())
                || WaCampaign.PARTIAL.equals(campaign.getStatus())) {
            throw new IllegalArgumentException("A campaign that is sending or sent cannot be cancelled.");
        }
        campaign.setStatus(WaCampaign.CANCELLED);
        campaign.setUpdatedAt(Instant.now());
        return campaignRepo.save(campaign);
    }

    private void dispatchAsync(final Long campaignId) {
        CompletableFuture.runAsync(new Runnable() {
            @Override
            public void run() {
                try {
                    executeSend(campaignId);
                } catch (Exception e) {
                    log.error("Campaign {} send failed", campaignId, e);
                }
            }
        });
    }

    /** Every minute: fire scheduled campaigns that are due. */
    @Scheduled(fixedDelay = 60000L)
    public void sendDueCampaigns() {
        try {
            for (WaCampaign due : campaignRepo.findByStatusAndScheduledAtLessThanEqual(
                    WaCampaign.SCHEDULED, Instant.now())) {
                due.setStatus(WaCampaign.SENDING);
                due.setUpdatedAt(Instant.now());
                campaignRepo.save(due);
                dispatchAsync(due.getId());
            }
        } catch (Exception e) {
            log.error("Scheduled campaign sweep failed", e);
        }
    }

    /**
     * The actual broadcast. Recipients are materialised first (unique per
     * number), opt-in is re-checked per lead right before each send, and every
     * outcome is recorded so a restart never re-sends a finished recipient.
     */
    public void executeSend(Long campaignId) {
        WaCampaign campaign = campaignRepo.findById(campaignId).orElse(null);
        if (campaign == null || !WaCampaign.SENDING.equals(campaign.getStatus())) {
            return;
        }
        Tenant tenant = tenantRepo.findById(campaign.getTenantId()).orElse(null);
        if (tenant == null) {
            failCampaign(campaign, "Tenant not found.");
            return;
        }
        String phoneNumberId = tenant.getMetaPhoneNumberId() != null
                && !tenant.getMetaPhoneNumberId().trim().isEmpty()
                ? tenant.getMetaPhoneNumberId().trim() : tenant.getWhatsappFrom();
        Map<String, Object> segment = parseMap(campaign.getSegmentJson());
        List<String> variables = parseList(campaign.getVariablesJson());

        Set<String> already = new HashSet<String>();
        for (WaCampaignRecipient existing : recipientRepo.findByCampaignIdOrderByIdAsc(campaignId)) {
            already.add(existing.getWaUser());
        }
        Audience audience = resolveAudience(tenant, segment);
        for (Lead lead : audience.eligible) {
            String phone = phoneFor(lead);
            if (phone == null || !already.add(phone)) {
                continue;
            }
            WaCampaignRecipient recipient = new WaCampaignRecipient();
            recipient.setCampaignId(campaignId);
            recipient.setTenantId(tenant.getId());
            recipient.setLeadId(lead.getId());
            recipient.setWaUser(phone);
            recipient.setName(lead.getName());
            recipientRepo.save(recipient);
        }

        int sent = 0;
        int failed = 0;
        String lastError = null;
        for (WaCampaignRecipient recipient : recipientRepo.findByCampaignIdOrderByIdAsc(campaignId)) {
            if (!WaCampaignRecipient.QUEUED.equals(recipient.getStatus())) {
                if (WaCampaignRecipient.FAILED.equals(recipient.getStatus())) {
                    failed++;
                } else if (!recipient.getStatus().startsWith("SKIPPED")) {
                    sent++;
                }
                continue;
            }
            Lead lead = recipient.getLeadId() == null ? null
                    : leadRepo.findById(recipient.getLeadId()).orElse(null);
            if (lead == null || !Boolean.TRUE.equals(lead.getWaOptIn())) {
                recipient.setStatus(WaCampaignRecipient.SKIPPED_OPTOUT);
                recipient.setError("Not opted in at send time — excluded.");
                recipientRepo.save(recipient);
                continue;
            }
            try {
                List<String> values = new ArrayList<String>();
                for (String variable : variables) {
                    values.add("{name}".equals(variable)
                            ? (lead.getName() == null || lead.getName().trim().isEmpty()
                                    ? "there" : lead.getName().trim())
                            : variable);
                }
                String wamid = meta.sendTemplate(phoneNumberId, recipient.getWaUser(),
                        campaign.getTemplateName(), campaign.getTemplateLanguage(), values);
                recipient.setWamid(emptyToNull(wamid));
                recipient.setStatus(WaCampaignRecipient.SENT);
                recipient.setSentAt(Instant.now());
                sent++;
            } catch (Exception e) {
                recipient.setStatus(WaCampaignRecipient.FAILED);
                recipient.setError(trim(e.getMessage(), 500));
                lastError = e.getMessage();
                failed++;
            }
            recipientRepo.save(recipient);
        }

        campaign = campaignRepo.findById(campaignId).orElse(campaign);
        campaign.setSentAt(Instant.now());
        campaign.setRecipientCount(sent + failed);
        campaign.setEstimatedCostRm(round2(meta.rateRm(campaign.getCategory()) * sent));
        campaign.setLastError(failed == 0 ? null : trim(lastError, 500));
        campaign.setStatus(sent == 0 && failed > 0 ? WaCampaign.FAILED
                : failed > 0 ? WaCampaign.PARTIAL : WaCampaign.SENT);
        campaign.setUpdatedAt(Instant.now());
        campaignRepo.save(campaign);
        log.info("Campaign {} finished status={} sent={} failed={}",
                campaignId, campaign.getStatus(), sent, failed);
    }

    private void failCampaign(WaCampaign campaign, String error) {
        campaign.setStatus(WaCampaign.FAILED);
        campaign.setLastError(error);
        campaign.setUpdatedAt(Instant.now());
        campaignRepo.save(campaign);
    }

    // ---------- tracking ----------

    /** Meta delivery webhook: sent/delivered/read/failed matched by wamid. */
    @Transactional
    public void noteStatus(String wamid, String state, String error) {
        if (wamid == null || wamid.isEmpty() || state == null) {
            return;
        }
        WaCampaignRecipient recipient = recipientRepo.findByWamid(wamid).orElse(null);
        if (recipient == null) {
            return;
        }
        Instant now = Instant.now();
        if ("delivered".equals(state)) {
            if (recipient.getDeliveredAt() == null) {
                recipient.setDeliveredAt(now);
            }
            if (WaCampaignRecipient.SENT.equals(recipient.getStatus())) {
                recipient.setStatus(WaCampaignRecipient.DELIVERED);
            }
        } else if ("read".equals(state)) {
            if (recipient.getDeliveredAt() == null) {
                recipient.setDeliveredAt(now);
            }
            if (recipient.getReadAt() == null) {
                recipient.setReadAt(now);
            }
            if (!WaCampaignRecipient.REPLIED.equals(recipient.getStatus())) {
                recipient.setStatus(WaCampaignRecipient.READ);
            }
        } else if ("failed".equals(state)) {
            recipient.setStatus(WaCampaignRecipient.FAILED);
            recipient.setError(trim(error, 500));
        } else {
            return;
        }
        recipientRepo.save(recipient);
    }

    /** First inbound reply after a campaign send credits that campaign. */
    @Transactional
    public void noteInboundReply(Tenant tenant, String waUser) {
        if (waUser == null) {
            return;
        }
        String phone = waUser.startsWith("+") ? waUser.substring(1) : waUser;
        List<WaCampaignRecipient> open = recipientRepo
                .findByTenantIdAndWaUserAndRepliedAtIsNullOrderByCreatedAtDesc(tenant.getId(), phone);
        Instant cutoff = Instant.now().minus(30, ChronoUnit.DAYS);
        for (WaCampaignRecipient recipient : open) {
            if (recipient.getSentAt() == null || recipient.getSentAt().isBefore(cutoff)) {
                continue;
            }
            recipient.setRepliedAt(Instant.now());
            if (recipient.getReadAt() == null) {
                recipient.setReadAt(Instant.now());
            }
            recipient.setStatus(WaCampaignRecipient.REPLIED);
            recipientRepo.save(recipient);
            return;
        }
    }

    @Transactional
    public WaCampaignRecipient markConversion(Tenant tenant, Long campaignId, Long recipientId,
                                              boolean converted, Double revenueRm) {
        requireCampaign(tenant, campaignId);
        WaCampaignRecipient recipient = recipientRepo.findByIdAndCampaignId(recipientId, campaignId)
                .orElseThrow(() -> new IllegalArgumentException("Recipient not found."));
        recipient.setConvertedAt(converted ? Instant.now() : null);
        recipient.setRevenueRm(converted ? revenueRm : null);
        return recipientRepo.save(recipient);
    }

    // ---------- views ----------

    public WaCampaign requireCampaign(Tenant tenant, Long campaignId) {
        WaCampaign campaign = campaignRepo.findByIdAndTenantId(campaignId, tenant.getId()).orElse(null);
        if (campaign == null) {
            throw new IllegalArgumentException("Campaign not found.");
        }
        return campaign;
    }

    public Map<String, Object> campaignView(WaCampaign campaign, boolean detail) {
        List<WaCampaignRecipient> recipients = recipientRepo.findByCampaignIdOrderByIdAsc(campaign.getId());
        int sent = 0;
        int delivered = 0;
        int read = 0;
        int replied = 0;
        int failed = 0;
        int skipped = 0;
        int conversions = 0;
        double revenue = campaign.getManualRevenueRm() == null ? 0 : campaign.getManualRevenueRm();
        Set<String> phones = new HashSet<String>();
        for (WaCampaignRecipient r : recipients) {
            phones.add(r.getWaUser());
            if (r.getSentAt() != null) {
                sent++;
            }
            if (r.getDeliveredAt() != null) {
                delivered++;
            }
            if (r.getReadAt() != null) {
                read++;
            }
            if (r.getRepliedAt() != null) {
                replied++;
            }
            if (WaCampaignRecipient.FAILED.equals(r.getStatus())) {
                failed++;
            }
            if (r.getStatus().startsWith("SKIPPED")) {
                skipped++;
            }
            if (r.getConvertedAt() != null) {
                conversions++;
                revenue += r.getRevenueRm() == null ? 0 : r.getRevenueRm();
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", campaign.getId());
        out.put("name", campaign.getName());
        out.put("status", campaign.getStatus());
        out.put("promotionId", campaign.getPromotionId());
        out.put("templateId", campaign.getTemplateId());
        out.put("templateName", campaign.getTemplateName());
        out.put("templateLanguage", campaign.getTemplateLanguage());
        out.put("category", campaign.getCategory());
        out.put("segment", parseMap(campaign.getSegmentJson()));
        out.put("variables", parseList(campaign.getVariablesJson()));
        out.put("scheduledAt", iso(campaign.getScheduledAt()));
        out.put("sentAt", iso(campaign.getSentAt()));
        out.put("createdAt", iso(campaign.getCreatedAt()));
        out.put("recipientCount", campaign.getRecipientCount());
        out.put("estimatedCostRm", campaign.getEstimatedCostRm());
        out.put("manualRevenueRm", campaign.getManualRevenueRm());
        out.put("lastError", campaign.getLastError());
        Map<String, Object> stats = new LinkedHashMap<String, Object>();
        stats.put("sent", sent);
        stats.put("delivered", delivered);
        stats.put("read", read);
        stats.put("replied", replied);
        stats.put("failed", failed);
        stats.put("skipped", skipped);
        stats.put("conversions", conversions);
        stats.put("revenueRm", round2(revenue));
        stats.put("readRate", delivered == 0 ? 0 : Math.round(1000.0 * read / delivered) / 10.0);
        out.put("stats", stats);
        if (campaign.getPromotionId() != null) {
            Promotion promo = promotionRepo.findById(campaign.getPromotionId()).orElse(null);
            if (promo != null && campaign.getTenantId().equals(promo.getTenantId())) {
                out.put("promo", promoView(promo));
            }
        }
        if (detail) {
            out.put("attribution", attribution(campaign, phones));
            List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
            for (WaCampaignRecipient r : recipients) {
                if (rows.size() >= 300) {
                    break;
                }
                rows.add(recipientView(r));
            }
            out.put("recipients", rows);
            out.put("recipientsTotal", recipients.size());
        }
        return out;
    }

    /**
     * Bookings and stamp redemptions from recipients after the send. Bookings
     * stay team-confirm-first; this only counts what the team confirmed.
     */
    private Map<String, Object> attribution(WaCampaign campaign, Set<String> phones) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        int bookings = 0;
        int confirmed = 0;
        int stampRedeemed = 0;
        int stampCards = 0;
        if (campaign.getSentAt() != null && !phones.isEmpty()) {
            for (BookingRequest booking : bookingRepo.findByTenantIdAndWaUserInAndCreatedAtAfter(
                    campaign.getTenantId(), phones, campaign.getSentAt())) {
                if (BookingRequest.REJECTED.equals(booking.getStatus())
                        || BookingRequest.CANCELLED.equals(booking.getStatus())
                        || BookingRequest.SUPERSEDED.equals(booking.getStatus())) {
                    continue;
                }
                bookings++;
                if (BookingRequest.CONFIRMED.equals(booking.getStatus())) {
                    confirmed++;
                }
            }
            for (LoyaltyCard card : loyaltyRepo.findByTenantIdAndWaUserIn(campaign.getTenantId(), phones)) {
                stampCards++;
                if (card.getRedeemedAt() != null && card.getRedeemedAt().isAfter(campaign.getSentAt())) {
                    stampRedeemed++;
                }
            }
        }
        out.put("bookingsAfterSend", bookings);
        out.put("bookingsConfirmed", confirmed);
        out.put("stampCards", stampCards);
        out.put("stampRedeemedAfterSend", stampRedeemed);
        return out;
    }

    public Map<String, Object> promoView(Promotion promo) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", promo.getId());
        out.put("title", promo.getTitle());
        out.put("details", promo.getDetails());
        out.put("category", promo.getCategory());
        out.put("stampGoal", promo.getStampGoal());
        out.put("startsOn", promo.getStartsOn() == null ? null : promo.getStartsOn().toString());
        out.put("endsOn", promo.getEndsOn() == null ? null : promo.getEndsOn().toString());
        out.put("active", promo.isActive());
        return out;
    }

    public Map<String, Object> templateView(WaTemplate template) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", template.getId());
        out.put("name", template.getName());
        out.put("language", template.getLanguage());
        out.put("category", template.getCategory());
        out.put("status", template.getStatus());
        out.put("headerText", template.getHeaderText());
        out.put("bodyText", template.getBodyText());
        out.put("footerText", template.getFooterText());
        out.put("buttons", template.getButtons());
        out.put("variableCount", template.variableCount());
        out.put("rateRm", round2(meta.rateRm(template.getCategory())));
        out.put("rejectionReason", template.getRejectionReason());
        out.put("syncedAt", iso(template.getSyncedAt()));
        return out;
    }

    public Map<String, Object> leadView(Lead lead) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", lead.getId());
        out.put("name", lead.getName());
        out.put("phone", phoneFor(lead));
        out.put("waUser", lead.getWaUser());
        out.put("channel", ChannelRouting.resolve(lead, lead.getWaUser()));
        out.put("stage", lead.getStatus() == null ? null : lead.getStatus().name());
        out.put("tags", lead.getCrmTags());
        out.put("converted", lead.isConverted());
        out.put("loyaltyStamps", lead.getLoyaltyStamps());
        out.put("optIn", lead.getWaOptIn());
        out.put("optInAt", iso(lead.getWaOptInAt()));
        out.put("optInSource", lead.getWaOptInSource());
        out.put("lastMessageAt", iso(lead.getLastMessageAt()));
        return out;
    }

    private Map<String, Object> recipientView(WaCampaignRecipient r) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", r.getId());
        out.put("leadId", r.getLeadId());
        out.put("name", r.getName());
        out.put("waUser", r.getWaUser());
        out.put("status", r.getStatus());
        out.put("error", r.getError());
        out.put("sentAt", iso(r.getSentAt()));
        out.put("deliveredAt", iso(r.getDeliveredAt()));
        out.put("readAt", iso(r.getReadAt()));
        out.put("repliedAt", iso(r.getRepliedAt()));
        out.put("convertedAt", iso(r.getConvertedAt()));
        out.put("revenueRm", r.getRevenueRm());
        return out;
    }

    // ---------- helpers ----------

    static String text(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    static String emptyToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    static Long longOrNull(Object value) {
        if (value == null || "".equals(String.valueOf(value).trim())) {
            return null;
        }
        try {
            return Long.valueOf(String.valueOf(value).trim().replaceAll("\\.0$", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static Instant instantOrNull(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(String.valueOf(value).trim());
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> mapOrEmpty(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : new LinkedHashMap<String, Object>();
    }

    static List<String> stringList(Object value) {
        List<String> out = new ArrayList<String>();
        if (value instanceof List) {
            for (Object item : (List<?>) value) {
                out.add(item == null ? "" : String.valueOf(item));
            }
        } else if (value instanceof String) {
            for (String line : ((String) value).split("\n")) {
                if (!line.trim().isEmpty()) {
                    out.add(line.trim());
                }
            }
        }
        return out;
    }

    static String join(List<String> values, String separator) {
        StringBuilder out = new StringBuilder();
        for (String value : values) {
            if (out.length() > 0) {
                out.append(separator);
            }
            out.append(value);
        }
        return out.toString();
    }

    static String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception e) {
            return null;
        }
    }

    static Map<String, Object> parseMap(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new LinkedHashMap<String, Object>();
        }
        try {
            return JSON.readValue(json, new TypeReference<Map<String, Object>>() { });
        } catch (Exception e) {
            return new LinkedHashMap<String, Object>();
        }
    }

    static List<String> parseList(String json) {
        if (json == null || json.trim().isEmpty()) {
            return new ArrayList<String>();
        }
        try {
            return JSON.readValue(json, new TypeReference<List<String>>() { });
        } catch (Exception e) {
            return new ArrayList<String>();
        }
    }

    static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    static String trim(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    static String iso(Instant instant) {
        return instant == null ? null : instant.toString();
    }

    // Kept for tests that build segments without JSON.
    static Map<String, Object> segmentOf(String key, Object value) {
        Map<String, Object> segment = new HashMap<String, Object>();
        segment.put(key, value);
        return segment;
    }
}
