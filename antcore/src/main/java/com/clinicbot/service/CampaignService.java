package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LoyaltyCard;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WaCampaign;
import com.clinicbot.domain.WaCampaignRecipient;
import com.clinicbot.domain.WaOptInRecord;
import com.clinicbot.domain.WaTemplate;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.LoyaltyCardRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaCampaignRecipientRepository;
import com.clinicbot.repository.WaCampaignRepository;
import com.clinicbot.repository.WaOptInRecordRepository;
import com.clinicbot.repository.WaTemplateRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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

    /** Meta messaging tier: unique customers per rolling 24h. Default tier-1
     *  250; raise WA_CAMPAIGN_DAILY_UNIQUE_CAP when Meta upgrades the tier. */
    @Value("${WA_CAMPAIGN_DAILY_UNIQUE_CAP:250}")
    private int dailyUniqueCap;
    @Value("${WA_CAMPAIGN_BATCH_SIZE:50}")
    private int batchSize;
    @Value("${WA_CAMPAIGN_BATCH_DELAY_MS:1000}")
    private long batchDelayMs;
    /** Max campaigns one contact may receive in 7 days. */
    @Value("${WA_CAMPAIGN_PER_CONTACT_7D_CAP:2}")
    private int perContact7dCap;
    /** Stop a broadcast when failures spike (block/report proxy). */
    @Value("${WA_CAMPAIGN_FAILURE_STOP_RATE:0.2}")
    private double failureStopRate;

    public long sentUnique24h(Tenant tenant) {
        return recipientRepo.countUniqueSentSince(tenant.getId(),
                Instant.now().minus(24, ChronoUnit.HOURS));
    }

    public long remainingToday(Tenant tenant) {
        return Math.max(0L, (long) dailyUniqueCap - sentUnique24h(tenant));
    }

    private void enforceSafeguards(Tenant tenant, WaTemplate template, int recipients) {
        String status = template == null ? "" : String.valueOf(template.getStatus());
        if (WaTemplate.PAUSED.equals(status) || WaTemplate.REJECTED.equals(status)
                || WaTemplate.DISABLED.equals(status)) {
            throw new IllegalArgumentException("Template \"" + template.getName() + "\" is " + status
                    + " by Meta (quality protection). Sending is blocked until Meta approves it again.");
        }
        long remaining = remainingToday(tenant);
        if (recipients > remaining) {
            throw new IllegalArgumentException("Messaging tier cap: " + recipients
                    + " recipients but only " + remaining + " of " + dailyUniqueCap
                    + " unique customers left in the rolling 24h window. "
                    + "Narrow the audience, wait, or raise the tier cap after a Meta tier upgrade.");
        }
    }

    private final WaCampaignRepository campaignRepo;
    private final WaCampaignRecipientRepository recipientRepo;
    private final WaTemplateRepository templateRepo;
    private final LeadRepository leadRepo;
    private final PromotionRepository promotionRepo;
    private final TenantRepository tenantRepo;
    private final BookingRequestRepository bookingRepo;
    private final LoyaltyCardRepository loyaltyRepo;
    private final WaOptInRecordRepository optInRepo;
    private final MetaWhatsAppService meta;

    public CampaignService(WaCampaignRepository campaignRepo,
                           WaCampaignRecipientRepository recipientRepo,
                           WaTemplateRepository templateRepo,
                           LeadRepository leadRepo,
                           PromotionRepository promotionRepo,
                           TenantRepository tenantRepo,
                           BookingRequestRepository bookingRepo,
                           LoyaltyCardRepository loyaltyRepo,
                           WaOptInRecordRepository optInRepo,
                           MetaWhatsAppService meta) {
        this.campaignRepo = campaignRepo;
        this.recipientRepo = recipientRepo;
        this.templateRepo = templateRepo;
        this.leadRepo = leadRepo;
        this.promotionRepo = promotionRepo;
        this.tenantRepo = tenantRepo;
        this.bookingRepo = bookingRepo;
        this.loyaltyRepo = loyaltyRepo;
        this.optInRepo = optInRepo;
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
        String tag = text(segment.get("tag"), "").trim();
        if (!tag.isEmpty() && !hasTag(lead, tag)) {
            return false;
        }
        if (!matchesLastInteraction(lead, text(segment.get("lastInteraction"), "any"), Instant.now())) {
            return false;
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

    /** Exact CRM tag token match (tag "vip" must not match "vip2"). */
    static boolean hasTag(Lead lead, String tag) {
        if (lead.getCrmTags() == null) {
            return false;
        }
        for (String token : lead.getCrmTags().split("[,;|]")) {
            if (token.trim().equalsIgnoreCase(tag.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Last-interaction segment on Lead.lastMessageAt. Null (old rows never
     * messaged) counts as "over_30d"/"never", never as recent.
     */
    static boolean matchesLastInteraction(Lead lead, String value, Instant now) {
        if (value == null || "any".equals(value)) {
            return true;
        }
        Instant last = lead.getLastMessageAt();
        if ("never".equals(value)) {
            return last == null;
        }
        if ("within_24h".equals(value)) {
            return last != null && !last.isBefore(now.minus(24, ChronoUnit.HOURS));
        }
        if ("within_7d".equals(value)) {
            return last != null && !last.isBefore(now.minus(7, ChronoUnit.DAYS));
        }
        if ("within_30d".equals(value)) {
            return last != null && !last.isBefore(now.minus(30, ChronoUnit.DAYS));
        }
        if ("over_30d".equals(value)) {
            return last == null || last.isBefore(now.minus(30, ChronoUnit.DAYS));
        }
        return true;
    }

    /**
     * Booking-status segment on the contact's LATEST booking (by lead id,
     * else phone). "pending" = still waiting for the team to confirm;
     * a campaign never confirms a booking itself.
     */
    static boolean matchesBookingStatus(String latestStatus, String value) {
        if (value == null || "any".equals(value)) {
            return true;
        }
        if ("none".equals(value)) {
            return latestStatus == null;
        }
        if (latestStatus == null) {
            return false;
        }
        if ("pending".equals(value)) {
            return BookingRequest.COLLECTING.equals(latestStatus)
                    || BookingRequest.SENT_TO_RECEPTIONIST.equals(latestStatus);
        }
        if ("confirmed".equals(value)) {
            return BookingRequest.CONFIRMED.equals(latestStatus);
        }
        if ("completed".equals(value)) {
            return BookingRequest.COMPLETED.equals(latestStatus);
        }
        if ("cancelled".equals(value)) {
            return BookingRequest.CANCELLED.equals(latestStatus)
                    || BookingRequest.REJECTED.equals(latestStatus)
                    || BookingRequest.EXPIRED.equals(latestStatus);
        }
        if ("no_show".equals(value)) {
            return BookingRequest.NO_SHOW.equals(latestStatus);
        }
        return true;
    }

    /**
     * Latest booking status per lead for this tenant, only loaded when the
     * segment actually filters on it. Keyed by lead id and by phone digits
     * so bookings made before lead linking still count.
     */
    private Map<String, String> latestBookingByLead(Tenant tenant, Map<String, Object> segment) {
        Map<String, String> out = new HashMap<String, String>();
        if (segment == null || "any".equals(text(segment.get("bookingStatus"), "any"))) {
            return out;
        }
        for (BookingRequest booking : bookingRepo.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (BookingRequest.SUPERSEDED.equals(booking.getStatus())) {
                continue;
            }
            if (booking.getLeadId() != null && !out.containsKey("lead:" + booking.getLeadId())) {
                out.put("lead:" + booking.getLeadId(), booking.getStatus());
            }
            String phone = booking.getPhone() == null ? "" : booking.getPhone().replaceAll("[^0-9]", "");
            if (!phone.isEmpty() && !out.containsKey("phone:" + phone)) {
                out.put("phone:" + phone, booking.getStatus());
            }
            String wa = booking.getWaUser() == null ? "" : booking.getWaUser().replaceAll("[^0-9]", "");
            if (!wa.isEmpty() && !out.containsKey("phone:" + wa)) {
                out.put("phone:" + wa, booking.getStatus());
            }
        }
        return out;
    }

    private static String bookingStatusFor(Lead lead, Map<String, String> latest) {
        if (latest.isEmpty()) {
            return null;
        }
        String byLead = lead.getId() == null ? null : latest.get("lead:" + lead.getId());
        if (byLead != null) {
            return byLead;
        }
        String phone = phoneFor(lead);
        return phone == null ? null : latest.get("phone:" + phone);
    }

    private boolean matchesAll(Lead lead, Map<String, Object> segment, Map<String, String> latestBookings) {
        return matchesSegment(lead, segment)
                && matchesBookingStatus(bookingStatusFor(lead, latestBookings),
                        text(segment == null ? null : segment.get("bookingStatus"), "any"));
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
        Map<String, String> latestBookings = latestBookingByLead(tenant, base);
        Set<String> seenPhones = new HashSet<String>();
        for (Lead lead : leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (!matchesAll(lead, base, latestBookings)) {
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
        Map<String, String> latestBookings = latestBookingByLead(tenant, segment);
        for (Lead lead : leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (matchesAll(lead, segment, latestBookings)) {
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
        return setOptIn(tenant, leadId, optIn, source, null);
    }

    @Transactional
    public Lead setOptIn(Tenant tenant, Long leadId, boolean optIn, String source, String actor) {
        Lead lead = leadRepo.findById(leadId).orElse(null);
        if (lead == null || !tenant.getId().equals(lead.getTenantId())) {
            throw new IllegalArgumentException("Contact not found.");
        }
        applyOptIn(tenant, lead, optIn, source, actor);
        return leadRepo.save(lead);
    }

    /** Append-only opt-in/out history for one contact, newest first. */
    public List<Map<String, Object>> optInHistory(Tenant tenant, Long leadId) {
        Lead lead = leadRepo.findById(leadId).orElse(null);
        if (lead == null || !tenant.getId().equals(lead.getTenantId())) {
            throw new IllegalArgumentException("Contact not found.");
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (WaOptInRecord record : optInRepo
                .findByTenantIdAndLeadIdOrderByCreatedAtDesc(tenant.getId(), leadId)) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("optIn", record.isOptIn());
            row.put("source", record.getSource());
            row.put("actor", record.getActor());
            row.put("at", iso(record.getCreatedAt()));
            out.add(row);
        }
        return out;
    }

    @Transactional
    public int setOptInBulk(Tenant tenant, List<Long> leadIds, Map<String, Object> segment,
                            boolean optIn, String source) {
        return setOptInBulk(tenant, leadIds, segment, optIn, source, null);
    }

    @Transactional
    public int setOptInBulk(Tenant tenant, List<Long> leadIds, Map<String, Object> segment,
                            boolean optIn, String source, String actor) {
        Set<Long> ids = new HashSet<Long>();
        if (leadIds != null) {
            ids.addAll(leadIds);
        }
        int changed = 0;
        Map<String, String> latestBookings = latestBookingByLead(tenant, segment);
        for (Lead lead : leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            boolean targeted = ids.contains(lead.getId())
                    || (segment != null && matchesAll(lead, withoutOptIn(segment), latestBookings));
            if (!targeted) {
                continue;
            }
            if (!Boolean.valueOf(optIn).equals(lead.getWaOptIn())) {
                applyOptIn(tenant, lead, optIn, source, actor);
                leadRepo.save(lead);
                changed++;
            }
        }
        return changed;
    }

    /**
     * Sets current opt-in state on the lead AND appends a history record
     * (source + time + actor). A repeat of the same state still records —
     * e.g. a second STOP is proof the customer asked again.
     */
    private void applyOptIn(Tenant tenant, Lead lead, boolean optIn, String source, String actor) {
        Instant now = Instant.now();
        lead.setWaOptIn(optIn);
        lead.setWaOptInAt(now);
        lead.setWaOptInSource(source);
        recordOptIn(tenant, lead.getId(), lead.getWaUser(), optIn, source, actor, now);
    }

    private void recordOptIn(Tenant tenant, Long leadId, String waUser, boolean optIn,
                             String source, String actor, Instant at) {
        WaOptInRecord record = new WaOptInRecord();
        record.setTenantId(tenant.getId());
        record.setLeadId(leadId);
        record.setWaUser(waUser);
        record.setOptIn(optIn);
        record.setSource(source);
        record.setActor(actor == null || actor.trim().isEmpty() ? null : actor.trim());
        record.setCreatedAt(at);
        optInRepo.save(record);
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
            applyOptIn(tenant, lead, optIn, "keyword", null);
            leadRepo.save(lead);
        } else {
            // STOP/START before any lead row: still record it. The contact
            // has no opt-in on file, so campaigns exclude them either way.
            recordOptIn(tenant, null, waUser, optIn, "keyword", null, Instant.now());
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
        tenant.setMetaTemplatesSyncedAt(Instant.now());
        tenant.setWhatsappLastSyncAt(Instant.now());
        tenantRepo.save(tenant);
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


    // ---------- starter templates ----------

    /** One starter template definition with EN/BM/ZH bodies. */
    static class StarterDef {
        final String name; final String category;
        final String en; final String ms; final String zh;
        final String[] buttonsEn; final String[] buttonsMs; final String[] buttonsZh;
        StarterDef(String name, String category, String en, String ms, String zh,
                   String[] buttonsEn, String[] buttonsMs, String[] buttonsZh) {
            this.name = name; this.category = category;
            this.en = en; this.ms = ms; this.zh = zh;
            this.buttonsEn = buttonsEn; this.buttonsMs = buttonsMs; this.buttonsZh = buttonsZh;
        }
        String body(String lang) { return "ms".equals(lang) ? ms : "zh_CN".equals(lang) ? zh : en; }
        String[] buttons(String lang) { return "ms".equals(lang) ? buttonsMs : "zh_CN".equals(lang) ? buttonsZh : buttonsEn; }
    }

    static final java.util.List<StarterDef> STARTERS = java.util.Arrays.asList(
        new StarterDef("promo_offer", "MARKETING",
            "Hi {{1}}, good news from {{2}}: {{3}}. Reply here and our team will help you book. Reply STOP to opt out.",
            "Hai {{1}}, berita baik daripada {{2}}: {{3}}. Balas di sini dan pasukan kami akan bantu anda membuat tempahan. Balas STOP untuk berhenti.",
            "您好 {{1}}，{{2}} 有好消息：{{3}}。直接回复这里，我们的团队会帮您预约。回复 STOP 退订。",
            new String[]{"Book now"}, new String[]{"Tempah sekarang"}, new String[]{"立即预约"}),
        new StarterDef("birthday_treat", "MARKETING",
            "Happy birthday, {{1}}! To celebrate, {{2}} has a treat for you: {{3}}. Reply here to claim it with our team. Reply STOP to opt out.",
            "Selamat hari lahir, {{1}}! Untuk meraikannya, {{2}} ada hadiah untuk anda: {{3}}. Balas di sini untuk menebusnya dengan pasukan kami. Balas STOP untuk berhenti.",
            "生日快乐，{{1}}！为庆祝您的生日，{{2}} 为您准备了小礼物：{{3}}。回复这里向团队领取。回复 STOP 退订。",
            new String[]{"Claim my treat"}, new String[]{"Tebus hadiah saya"}, new String[]{"领取礼物"}),
        new StarterDef("winback", "MARKETING",
            "Hi {{1}}, we miss you at {{2}}. It has been a while since your last visit — reply here and our team will help you book your next session. Reply STOP to opt out.",
            "Hai {{1}}, kami rindukan anda di {{2}}. Sudah lama sejak kunjungan terakhir anda — balas di sini dan pasukan kami akan bantu anda menempah sesi seterusnya. Balas STOP untuk berhenti.",
            "您好 {{1}}，{{2}} 想念您了。距离您上次光临已有一段时间 — 回复这里，我们的团队会帮您预约下一次。回复 STOP 退订。",
            new String[]{"Book a session"}, new String[]{"Tempah sesi"}, new String[]{"预约一次"}),
        new StarterDef("stamp_reward_ready", "UTILITY",
            "Hi {{1}}, your stamp card at {{2}} is full — your reward is ready to redeem on your next visit. Reply here to book with our team.",
            "Hai {{1}}, kad setem anda di {{2}} sudah penuh — ganjaran anda sedia ditebus pada kunjungan seterusnya. Balas di sini untuk menempah dengan pasukan kami.",
            "您好 {{1}}，您在 {{2}} 的集章卡已集满 — 下次光临时即可兑换奖励。回复这里向团队预约。",
            new String[]{"Book now"}, new String[]{"Tempah sekarang"}, new String[]{"立即预约"}),
        new StarterDef("no_show_recovery", "UTILITY",
            "Hi {{1}}, we noticed you could not make your appointment at {{2}} ({{3}}). No worries — reply here and our team will help you rebook. Reply STOP to opt out.",
            "Hai {{1}}, kami perasan anda tidak dapat hadir ke temujanji di {{2}} ({{3}}). Tiada masalah — balas di sini dan pasukan kami akan bantu anda tempah masa baharu. Balas STOP untuk berhenti.",
            "您好 {{1}}，我们留意到您未能出席在 {{2}} 的预约（{{3}}）。没关系 — 直接回复这里，我们的团队会帮您重新安排时间。回复 STOP 退订。",
            new String[]{"Rebook"}, new String[]{"Tempah semula"}, new String[]{"重新预约"}),
        new StarterDef("abandoned_enquiry", "MARKETING",
            "Hi {{1}}, thanks for enquiring at {{2}} about {{3}}. Still interested? Reply here and our team will help you book. Reply STOP to opt out.",
            "Hai {{1}}, terima kasih kerana bertanya di {{2}} tentang {{3}}. Masih berminat? Balas di sini dan pasukan kami akan bantu anda membuat tempahan. Balas STOP untuk berhenti.",
            "您好 {{1}}，感谢您咨询 {{2}} 的 {{3}}。还感兴趣吗？回复这里，我们的团队会帮您预约。回复 STOP 退订。",
            new String[]{"Book now"}, new String[]{"Tempah sekarang"}, new String[]{"立即预约"}),
        new StarterDef("review_request", "UTILITY",
            "Hi {{1}}, thank you for visiting {{2}}. If you were happy with your visit, we would really appreciate a review: {{3}}. Reply STOP to opt out.",
            "Hai {{1}}, terima kasih kerana melawat {{2}}. Jika anda berpuas hati, kami amat menghargai ulasan anda: {{3}}. Balas STOP untuk berhenti.",
            "您好 {{1}}，感谢您光临 {{2}}。如果您满意我们的服务，欢迎留下评价：{{3}}。回复 STOP 退订。",
            new String[]{"Leave a review"}, new String[]{"Tulis ulasan"}, new String[]{"留下评价"})
    );

    public static final String BIRTHDAY_TEMPLATE_NAME = "birthday_treat";

    /**
     * One-click starter pack: creates + submits each starter template to Meta
     * (EN/BM/ZH). Idempotent — APPROVED/PENDING are left alone, REJECTED/PAUSED
     * are reported with Meta's reason and never auto-resubmitted (name cooldown).
     * appointment_reminder is ensured by the existing reminder flow.
     */
    @Transactional
    public Map<String, Object> createStarterTemplates(Tenant tenant) {
        try {
            syncFromMeta(tenant);
        } catch (RuntimeException ex) {
            log.warn("Starter pack sync failed tenant={}: {}", tenant.getCode(), ex.getMessage());
        }
        String[] languages = {"en", "ms", "zh_CN"};
        List<Map<String, Object>> results = new ArrayList<Map<String, Object>>();
        int submitted = 0;
        int skipped = 0;
        for (StarterDef def : STARTERS) {
            for (String lang : languages) {
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("name", def.name);
                row.put("language", lang);
                row.put("category", def.category);
                WaTemplate existing = templateRepo
                        .findByTenantIdAndNameAndLanguage(tenant.getId(), def.name, lang)
                        .orElse(null);
                String status = existing == null ? null
                        : String.valueOf(existing.getStatus()).toUpperCase();
                if (status != null && !WaTemplate.LOCAL_DRAFT.equals(status)) {
                    row.put("status", status);
                    row.put("note", WaTemplate.APPROVED.equals(status) ? "Already approved."
                            : WaTemplate.PENDING.equals(status) ? "Already submitted, waiting for Meta approval."
                            : "Meta status is " + status
                                    + (existing.getRejectionReason() == null ? ""
                                            : " (" + existing.getRejectionReason() + ")")
                                    + " — fix in Meta Business Suite; not auto-resubmitted.");
                    skipped++;
                    results.add(row);
                    continue;
                }
                Map<String, Object> body = new HashMap<String, Object>();
                body.put("name", def.name);
                body.put("language", lang);
                body.put("category", def.category);
                body.put("bodyText", def.body(lang));
                body.put("buttons", java.util.Arrays.asList(def.buttons(lang)));
                try {
                    Map<String, Object> out = createTemplate(tenant, body);
                    WaTemplate created = templateRepo
                            .findByTenantIdAndNameAndLanguage(tenant.getId(), def.name, lang)
                            .orElse(existing);
                    row.put("status", created == null ? "FAILED"
                            : String.valueOf(created.getStatus()).toUpperCase());
                    row.put("note", out.get("note"));
                    if (WaTemplate.PENDING.equals(row.get("status"))) {
                        submitted++;
                    } else {
                        skipped++;
                    }
                } catch (RuntimeException ex) {
                    row.put("status", "FAILED");
                    row.put("note", ex.getMessage());
                    skipped++;
                }
                results.add(row);
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("results", results);
        out.put("submitted", submitted);
        out.put("skipped", skipped);
        out.put("note", "Submitted templates need Meta approval before they can send. "
                + "Use Sync from Meta to refresh approval status. appointment_reminder is created automatically by booking reminders.");
        return out;
    }

    // ---------- birthday automation ----------

    public Map<String, Object> birthdayView(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("enabled", Boolean.TRUE.equals(tenant.getBirthdayEnabled()));
        out.put("treat", tenant.getBirthdayTreat());
        out.put("daysBefore", tenant.getBirthdayDaysBefore() == null ? 0 : tenant.getBirthdayDaysBefore());
        out.put("templateName", tenant.getBirthdayTemplateName() == null
                ? BIRTHDAY_TEMPLATE_NAME : tenant.getBirthdayTemplateName());
        out.put("lastRunAt", iso(tenant.getBirthdayLastRunAt()));
        out.put("lastSentCount", tenant.getBirthdayLastSentCount());
        out.put("lastError", tenant.getBirthdayLastError());
        LocalDate target = LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur"))
                .plusDays(tenant.getBirthdayDaysBefore() == null ? 0 : tenant.getBirthdayDaysBefore());
        int due = 0;
        int withBirthday = 0;
        for (Lead lead : leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            if (parseBirthday(lead.getBirthday()) != null) {
                withBirthday++;
                if (birthdayDue(lead, target) && Boolean.TRUE.equals(lead.getWaOptIn())
                        && phoneFor(lead) != null) {
                    due++;
                }
            }
        }
        out.put("contactsWithBirthday", withBirthday);
        out.put("dueNextRun", due);
        WaTemplate template = approvedTemplateByName(tenant, String.valueOf(out.get("templateName")));
        out.put("templateApproved", template != null);
        out.put("templateStatus", templateStatusByName(tenant, String.valueOf(out.get("templateName"))));
        return out;
    }

    @Transactional
    public Map<String, Object> updateBirthdaySettings(Tenant tenant, Map<String, Object> body) {
        if (body.containsKey("enabled")) {
            tenant.setBirthdayEnabled(Boolean.TRUE.equals(body.get("enabled")));
        }
        if (body.containsKey("treat")) {
            tenant.setBirthdayTreat(emptyToNull(text(body.get("treat"), "")));
        }
        if (body.containsKey("daysBefore")) {
            int days = 0;
            try {
                days = Integer.parseInt(String.valueOf(body.get("daysBefore")).trim());
            } catch (Exception ignored) {
                days = 0;
            }
            tenant.setBirthdayDaysBefore(Math.max(0, Math.min(30, days)));
        }
        if (body.containsKey("templateName")) {
            tenant.setBirthdayTemplateName(emptyToNull(text(body.get("templateName"), "")));
        }
        tenantRepo.save(tenant);
        return birthdayView(tenant);
    }

    /** Staff edits a contact birthday (yyyy-MM-dd or dd/mm[/yyyy]); blank clears. */
    @Transactional
    public Lead setBirthday(Tenant tenant, Long leadId, String birthday) {
        Lead lead = leadRepo.findById(leadId).orElse(null);
        if (lead == null || !tenant.getId().equals(lead.getTenantId())) {
            throw new IllegalArgumentException("Contact not found.");
        }
        if (birthday == null || birthday.trim().isEmpty()) {
            lead.setBirthday(null);
        } else {
            LocalDate parsed = parseBirthdayInput(birthday);
            if (parsed == null) {
                throw new IllegalArgumentException("Birthday must be a date like 1990-05-20 or 20/05.");
            }
            lead.setBirthday(parsed.toString());
        }
        return leadRepo.save(lead);
    }

    static LocalDate parseBirthday(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (Exception e) {
            return null;
        }
    }

    /** Accepts yyyy-MM-dd, dd/mm/yyyy, dd-mm-yyyy, dd/mm, dd-mm (year optional). */
    static LocalDate parseBirthdayInput(String value) {
        if (value == null) {
            return null;
        }
        String v = value.trim();
        LocalDate iso = parseBirthday(v);
        if (iso != null) {
            return iso;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(\\d{1,2})[/\\-.](\\d{1,2})(?:[/\\-.](\\d{2,4}))?$").matcher(v);
        if (!m.matches()) {
            return null;
        }
        int day = Integer.parseInt(m.group(1));
        int month = Integer.parseInt(m.group(2));
        int year = m.group(3) == null ? 2000 : Integer.parseInt(m.group(3));
        if (year < 100) {
            year += year <= 30 ? 2000 : 1900;
        }
        try {
            return LocalDate.of(year, month, day);
        } catch (Exception e) {
            return null;
        }
    }

    /** Due when month/day matches target (Feb 29 celebrates Feb 28 in non-leap years), once per year. */
    static boolean birthdayDue(Lead lead, LocalDate target) {
        LocalDate birthday = parseBirthday(lead.getBirthday());
        if (birthday == null || target == null) {
            return false;
        }
        if (lead.getBirthdayLastSentYear() != null
                && lead.getBirthdayLastSentYear().intValue() == target.getYear()) {
            return false;
        }
        int day = birthday.getDayOfMonth();
        if (birthday.getMonthValue() == 2 && day == 29 && !target.isLeapYear()) {
            day = 28;
        }
        return birthday.getMonthValue() == target.getMonthValue() && day == target.getDayOfMonth();
    }

    WaTemplate approvedTemplateByName(Tenant tenant, String name) {
        WaTemplate fallback = null;
        for (WaTemplate t : templateRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (!name.equalsIgnoreCase(String.valueOf(t.getName())) || !t.isApproved()) {
                continue;
            }
            if ("en".equalsIgnoreCase(String.valueOf(t.getLanguage()))) {
                return t;
            }
            if (fallback == null) {
                fallback = t;
            }
        }
        return fallback;
    }

    private String templateStatusByName(Tenant tenant, String name) {
        String status = null;
        for (WaTemplate t : templateRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (name.equalsIgnoreCase(String.valueOf(t.getName()))) {
                if (t.isApproved()) {
                    return WaTemplate.APPROVED;
                }
                status = String.valueOf(t.getStatus()).toUpperCase();
            }
        }
        return status;
    }

    @Scheduled(cron = "0 0 9 * * *", zone = "Asia/Kuala_Lumpur")
    public void sendBirthdayTreatsDaily() {
        for (Tenant tenant : tenantRepo.findAll()) {
            if (tenant.isRemoved() || !Boolean.TRUE.equals(tenant.getBirthdayEnabled())) {
                continue;
            }
            try {
                runBirthdayAutomation(tenant, LocalDate.now(ZoneId.of("Asia/Kuala_Lumpur")));
            } catch (RuntimeException ex) {
                log.warn("Birthday automation failed tenant={}: {}", tenant.getCode(), ex.getMessage());
            }
        }
    }

    /**
     * Sends the birthday template to opted-in contacts whose birthday falls
     * daysBefore days from today. One per contact per year; opt-out and
     * no-phone contacts are never sent. Only an APPROVED template sends.
     */
    @Transactional
    public Map<String, Object> runBirthdayAutomation(Tenant tenant, LocalDate today) {
        int daysBefore = tenant.getBirthdayDaysBefore() == null ? 0 : tenant.getBirthdayDaysBefore();
        LocalDate target = today.plusDays(daysBefore);
        String templateName = tenant.getBirthdayTemplateName() == null
                || tenant.getBirthdayTemplateName().trim().isEmpty()
                ? BIRTHDAY_TEMPLATE_NAME : tenant.getBirthdayTemplateName().trim();
        WaTemplate template = approvedTemplateByName(tenant, templateName);
        int sent = 0;
        int failed = 0;
        int due = 0;
        String error = null;
        List<Lead> leads = leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        for (Lead lead : leads) {
            if (!birthdayDue(lead, target) || !Boolean.TRUE.equals(lead.getWaOptIn())) {
                continue;
            }
            String phone = phoneFor(lead);
            if (phone == null) {
                continue;
            }
            due++;
            if (template == null) {
                continue;
            }
            try {
                List<String> variables = new ArrayList<String>();
                int vars = WaTemplate.countVariables(template.getBodyText());
                String treat = tenant.getBirthdayTreat() == null
                        || tenant.getBirthdayTreat().trim().isEmpty()
                        ? "a birthday treat" : tenant.getBirthdayTreat().trim();
                String[] values = {
                        lead.getName() == null || lead.getName().trim().isEmpty()
                                ? "there" : lead.getName().trim(),
                        tenant.getName(), treat};
                for (int i = 0; i < vars; i++) {
                    variables.add(values[Math.min(i, values.length - 1)]);
                }
                String phoneNumberId = tenant.getMetaPhoneNumberId() != null
                        && !tenant.getMetaPhoneNumberId().trim().isEmpty()
                        ? tenant.getMetaPhoneNumberId().trim() : tenant.getWhatsappFrom();
                meta.sendTemplate(phoneNumberId, phone, template.getName(),
                        template.getLanguage(), variables);
                lead.setBirthdayLastSentYear(target.getYear());
                leadRepo.save(lead);
                sent++;
            } catch (RuntimeException ex) {
                failed++;
                error = ex.getMessage();
                log.warn("Birthday send failed tenant={} lead={}: {}",
                        tenant.getCode(), lead.getId(), ex.getMessage());
            }
        }
        if (template == null && due > 0) {
            String status = templateStatusByName(tenant, templateName);
            error = "Birthday template \"" + templateName + "\" is not approved yet"
                    + (status == null ? " (not created — use Create starter templates)"
                            : " (Meta status: " + status + ")")
                    + ", so " + due + " birthday message(s) were not sent.";
        }
        tenant.setBirthdayLastRunAt(Instant.now());
        tenant.setBirthdayLastSentCount(sent);
        tenant.setBirthdayLastError(error);
        tenantRepo.save(tenant);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("due", due);
        out.put("sent", sent);
        out.put("failed", failed);
        out.put("error", error);
        out.put("birthday", birthdayView(tenant));
        return out;
    }

    // ---------- opt-in / birthday capture in chat ----------

    static boolean isYes(String text) {
        if (text == null) return false;
        String v = text.trim().toLowerCase().replaceAll("[.!。]+$", "").trim();
        return v.equals("yes") || v.equals("ya") || v.equals("ok") || v.equals("okay")
                || v.equals("sure") || v.equals("boleh") || v.equals("好") || v.equals("好的")
                || v.equals("可以") || v.equals("要");
    }

    static boolean isNo(String text) {
        if (text == null) return false;
        String v = text.trim().toLowerCase().replaceAll("[.!。]+$", "").trim();
        return v.equals("no") || v.equals("tidak") || v.equals("tak nak") || v.equals("不要")
                || v.equals("不用") || v.equals("不必");
    }

    /**
     * Handles a reply to the bot's opt-in / birthday question. Returns the
     * confirmation to send, or null for normal bot flow. Consent is recorded
     * with timestamp + source "chat".
     */
    @Transactional
    public String handleConsentReply(Tenant tenant, String waUser, String text) {
        Lead lead = leadRepo.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        if (lead == null || lead.getIntakePending() == null) {
            return null;
        }
        if ("wa_opt_in".equals(lead.getIntakePending())) {
            if (isYes(text)) {
                applyOptIn(tenant, lead, true, "chat", null);
                if (parseBirthday(lead.getBirthday()) == null) {
                    lead.setIntakePending("birthday");
                    leadRepo.save(lead);
                    return "Thank you! You'll receive our offers and birthday treats here. "
                            + "May I know your birthday (day/month, e.g. 20/05) so we can send your birthday treat?";
                }
                lead.setIntakePending(null);
                leadRepo.save(lead);
                return "Thank you! You'll receive our offers and birthday treats here. Reply STOP anytime to opt out.";
            }
            if (isNo(text)) {
                applyOptIn(tenant, lead, false, "chat", null);
                lead.setIntakePending(null);
                leadRepo.save(lead);
                return "No problem — we won't send you offers. You can reply START anytime if you change your mind.";
            }
            lead.setIntakePending(null);
            leadRepo.save(lead);
            return null;
        }
        if ("birthday".equals(lead.getIntakePending())) {
            LocalDate parsed = parseBirthdayInput(text);
            lead.setIntakePending(null);
            if (parsed != null) {
                lead.setBirthday(parsed.toString());
                leadRepo.save(lead);
                return "Saved — we'll send your birthday treat when the day comes. Thank you!";
            }
            leadRepo.save(lead);
            return null;
        }
        return null;
    }

    /**
     * After a booking reply, politely asks once for opt-in (and birthday).
     * Returns the follow-up message to send, or null when not appropriate:
     * already decided, already asked, or the reply was not about a booking.
     */
    @Transactional
    public String maybeAskOptIn(Tenant tenant, String waUser, String botAnswer) {
        if (botAnswer == null) {
            return null;
        }
        String answer = botAnswer.toLowerCase();
        boolean bookingReply = answer.contains("team for confirmation")
                || answer.contains("booking is confirmed")
                || answer.contains("booking request")
                || answer.contains("预约") || answer.contains("tempahan");
        if (!bookingReply) {
            return null;
        }
        Lead lead = leadRepo.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        if (lead == null || lead.getWaOptIn() != null || lead.getWaOptInAskedAt() != null
                || lead.getIntakePending() != null) {
            return null;
        }
        lead.setWaOptInAskedAt(Instant.now());
        lead.setIntakePending("wa_opt_in");
        leadRepo.save(lead);
        return "One quick thing: would you like to receive our offers and a birthday treat "
                + "on WhatsApp? Reply YES to subscribe or NO to skip. You can reply STOP anytime.";
    }

    // ---------- campaigns ----------

    /** One drip follow-up step: an approved template sent delayDays after step 1. */
    static class DripStep {
        int delayDays;
        WaTemplate template;
        List<String> variables;
    }

    /**
     * Parses/validates drip follow-ups from the portal. Max 4 follow-ups
     * (5 messages total), delays 1-90 days after the first send and strictly
     * increasing, templates tenant-scoped. When sending/scheduling, every
     * step template must be Meta-approved — steps land days later, outside
     * the 24-hour window, so a free-text message is never an option.
     */
    List<DripStep> parseDripSteps(Tenant tenant, Object raw, boolean sending) {
        List<DripStep> steps = new ArrayList<DripStep>();
        if (!(raw instanceof List)) {
            return steps;
        }
        List<?> list = (List<?>) raw;
        if (list.size() > 4) {
            throw new IllegalArgumentException("A drip sequence can have at most 4 follow-up steps.");
        }
        int previousDelay = 0;
        int index = 0;
        for (Object item : list) {
            index++;
            Map<String, Object> map = mapOrEmpty(item);
            DripStep step = new DripStep();
            Object delay = map.get("delayDays");
            step.delayDays = delay instanceof Number ? ((Number) delay).intValue()
                    : parseIntOrZero(text(delay, ""));
            if (step.delayDays < 1 || step.delayDays > 90) {
                throw new IllegalArgumentException("Drip step " + (index + 1)
                        + ": pick a delay between 1 and 90 days after the first send.");
            }
            if (step.delayDays <= previousDelay) {
                throw new IllegalArgumentException("Drip steps must be in order — each step's delay "
                        + "must be later than the step before it.");
            }
            previousDelay = step.delayDays;
            Long stepTemplateId = longOrNull(map.get("templateId"));
            step.template = stepTemplateId == null ? null
                    : templateRepo.findByIdAndTenantId(stepTemplateId, tenant.getId()).orElse(null);
            if (step.template == null) {
                throw new IllegalArgumentException("Drip step " + (index + 1) + ": pick a template.");
            }
            if (sending && !step.template.isApproved()) {
                throw new IllegalArgumentException("Drip step " + (index + 1) + " template \""
                        + step.template.getName() + "\" is " + step.template.getStatus()
                        + ". Follow-ups send outside the 24-hour window, so only Meta-approved "
                        + "templates can be used.");
            }
            step.variables = stringList(map.get("variables"));
            steps.add(step);
        }
        return steps;
    }

    private static int parseIntOrZero(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    public Map<String, Object> preview(Tenant tenant, Map<String, Object> segment, Long templateId) {
        return preview(tenant, segment, templateId, null);
    }

    public Map<String, Object> preview(Tenant tenant, Map<String, Object> segment, Long templateId,
                                       Object dripStepsRaw) {
        Audience audience = resolveAudience(tenant, segment);
        WaTemplate template = templateId == null ? null
                : templateRepo.findByIdAndTenantId(templateId, tenant.getId()).orElse(null);
        double rate = meta.rateRm(template == null ? "MARKETING" : template.getCategory());
        List<DripStep> steps = parseDripSteps(tenant, dripStepsRaw, false);
        double totalRate = rate;
        for (DripStep step : steps) {
            totalRate += meta.rateRm(step.template.getCategory());
        }
        // 24-hour customer-service window: inside it the bot can reply free;
        // outside it WhatsApp requires an approved template (which is all a
        // broadcast ever sends, so the rule holds for every recipient).
        Instant windowStart = Instant.now().minus(24, ChronoUnit.HOURS);
        int inside24h = 0;
        for (Lead lead : audience.eligible) {
            if (lead.getLastMessageAt() != null && !lead.getLastMessageAt().isBefore(windowStart)) {
                inside24h++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("matched", audience.matched);
        out.put("recipients", audience.eligible.size());
        out.put("excludedOptOut", audience.excludedOptOut);
        out.put("excludedUnknown", audience.excludedUnknown);
        out.put("excludedNoPhone", audience.excludedNoPhone);
        out.put("excludedDuplicate", audience.excludedDuplicate);
        out.put("inside24h", inside24h);
        out.put("outside24h", audience.eligible.size() - inside24h);
        out.put("requiresApprovedTemplate", audience.eligible.size() - inside24h > 0);
        out.put("category", template == null ? "MARKETING" : template.getCategory());
        out.put("rateRm", round2(rate));
        out.put("dripSteps", steps.size());
        out.put("firstSendCostRm", round2(rate * audience.eligible.size()));
        out.put("estimatedCostRm", round2(totalRate * audience.eligible.size()));
        out.put("templateApproved", template != null && template.isApproved());
        out.put("duplicateWarning", duplicateWarning(tenant, template));
        out.put("templateStatus", template == null ? null : template.getStatus());
        out.put("qualityWarning", template != null && (WaTemplate.PAUSED.equals(template.getStatus())
                || WaTemplate.REJECTED.equals(template.getStatus())
                || WaTemplate.DISABLED.equals(template.getStatus()))
                ? "Template is " + template.getStatus() + " by Meta — sending blocked."
                : template != null && !template.isApproved()
                ? "Template is not Meta-approved yet — sending blocked." : null);
        out.put("dailyUniqueCap", dailyUniqueCap);
        out.put("sentUnique24h", sentUnique24h(tenant));
        out.put("remainingToday", remainingToday(tenant));
        out.put("willExceedTierCap", audience.eligible.size() > remainingToday(tenant));
        out.put("perContact7dCap", perContact7dCap);
        out.put("batchSize", batchSize);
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
        return create(tenant, body, null);
    }

    /**
     * Creates a broadcast (step 1) plus any drip follow-up steps as linked
     * campaigns in the same WhatsApp Campaigns home. Sending or scheduling
     * needs explicit owner confirmation after the recipient preview —
     * drafts do not. The promo/birthday definitions are never duplicated:
     * a campaign only references the linked promo event.
     */
    @Transactional
    public WaCampaign create(Tenant tenant, Map<String, Object> body, String actor) {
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
        if (sending && !Boolean.TRUE.equals(body.get("ownerConfirmed"))) {
            throw new IllegalArgumentException("Owner confirmation needed: check the recipient "
                    + "count and cost in the preview, then tick confirm before sending.");
        }
        if (sending && !template.isApproved()) {
            throw new IllegalArgumentException("Template \"" + template.getName() + "\" is "
                    + template.getStatus() + ". Only Meta-approved templates can be broadcast — "
                    + "recipients outside the 24-hour window cannot receive free-text messages.");
        }
        List<DripStep> dripSteps = parseDripSteps(tenant, body.get("dripSteps"), sending);
        Map<String, Object> segment = mapOrEmpty(body.get("segment"));
        Audience audience = resolveAudience(tenant, segment);
        if (sending) {
            enforceSafeguards(tenant, template, audience.eligible.size());
        }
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
        if (!dripSteps.isEmpty()) {
            campaign.setDripStep(1);
            campaign.setDripDelayDays(0);
        }
        if (sending) {
            campaign.setConfirmedBy(actor == null || actor.trim().isEmpty() ? null : actor.trim());
            campaign.setConfirmedAt(Instant.now());
        }
        campaign.setUpdatedAt(Instant.now());
        campaign = campaignRepo.save(campaign);
        Instant firstSendAt = "schedule".equals(mode) ? campaign.getScheduledAt() : Instant.now();
        int stepNumber = 1;
        for (DripStep step : dripSteps) {
            stepNumber++;
            WaCampaign child = new WaCampaign();
            child.setTenantId(tenant.getId());
            child.setName(campaign.getName() + " · Step " + stepNumber);
            child.setPromotionId(promotionId);
            child.setTemplateId(step.template.getId());
            child.setTemplateName(step.template.getName());
            child.setTemplateLanguage(step.template.getLanguage());
            child.setCategory(step.template.getCategory());
            child.setSegmentJson(campaign.getSegmentJson());
            child.setVariablesJson(toJson(step.variables.isEmpty()
                    ? stringList(body.get("variables")) : step.variables));
            child.setClientRequestId(clientRequestId == null ? null
                    : clientRequestId + ":step" + stepNumber);
            child.setRecipientCount(audience.eligible.size());
            child.setEstimatedCostRm(round2(
                    meta.rateRm(step.template.getCategory()) * audience.eligible.size()));
            child.setParentCampaignId(campaign.getId());
            child.setDripStep(stepNumber);
            child.setDripDelayDays(step.delayDays);
            child.setConfirmedBy(campaign.getConfirmedBy());
            child.setConfirmedAt(campaign.getConfirmedAt());
            if (sending) {
                child.setStatus(WaCampaign.SCHEDULED);
                child.setScheduledAt(firstSendAt.plus(step.delayDays, ChronoUnit.DAYS));
            } else {
                child.setStatus(WaCampaign.DRAFT);
            }
            child.setUpdatedAt(Instant.now());
            campaignRepo.save(child);
        }
        if ("now".equals(mode)) {
            dispatchAsync(campaign.getId());
        }
        return campaign;
    }

    /** Send a draft/scheduled campaign now. Status guard stops a double-send. */
    @Transactional
    public WaCampaign sendNow(Tenant tenant, Long campaignId) {
        return sendNow(tenant, campaignId, null, true);
    }

    /**
     * Owner-confirmed send of a draft/scheduled campaign. Drip follow-ups
     * still in draft are scheduled from now by their delay; every step
     * template must be approved before anything sends.
     */
    @Transactional
    public WaCampaign sendNow(Tenant tenant, Long campaignId, String actor, boolean ownerConfirmed) {
        if (!ownerConfirmed) {
            throw new IllegalArgumentException("Owner confirmation needed: check the recipient "
                    + "count, then tick confirm before sending.");
        }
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
        enforceSafeguards(tenant, template,
                resolveAudience(tenant, parseMap(campaign.getSegmentJson())).eligible.size());
        List<WaCampaign> children = campaignRepo.findByParentCampaignIdOrderByDripStepAsc(campaignId);
        for (WaCampaign child : children) {
            if (!WaCampaign.DRAFT.equals(child.getStatus())
                    && !WaCampaign.SCHEDULED.equals(child.getStatus())) {
                continue;
            }
            WaTemplate childTemplate = child.getTemplateId() == null ? null
                    : templateRepo.findByIdAndTenantId(child.getTemplateId(), tenant.getId()).orElse(null);
            if (childTemplate == null || !childTemplate.isApproved()) {
                throw new IllegalArgumentException("Drip step " + child.getDripStep()
                        + " template is not Meta-approved yet, so nothing was sent.");
            }
        }
        Instant now = Instant.now();
        for (WaCampaign child : children) {
            if (WaCampaign.DRAFT.equals(child.getStatus())) {
                int delay = child.getDripDelayDays() == null ? 1 : child.getDripDelayDays();
                child.setStatus(WaCampaign.SCHEDULED);
                child.setScheduledAt(now.plus(delay, ChronoUnit.DAYS));
                child.setConfirmedBy(actor == null || actor.trim().isEmpty() ? null : actor.trim());
                child.setConfirmedAt(now);
                child.setUpdatedAt(now);
                campaignRepo.save(child);
            }
        }
        int claimed = campaignRepo.claimStatus(campaignId, campaign.getStatus(),
                WaCampaign.SENDING, now);
        if (claimed == 0) {
            throw new IllegalArgumentException("This campaign was already sent. Duplicate sends are blocked.");
        }
        campaign.setStatus(WaCampaign.SENDING);
        campaign.setScheduledAt(null);
        campaign.setConfirmedBy(actor == null || actor.trim().isEmpty() ? null : actor.trim());
        campaign.setConfirmedAt(now);
        campaign.setUpdatedAt(now);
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
        WaCampaign saved = campaignRepo.save(campaign);
        // Cancelling step 1 stops the whole drip sequence still to come.
        for (WaCampaign child : campaignRepo.findByParentCampaignIdOrderByDripStepAsc(campaignId)) {
            if (WaCampaign.DRAFT.equals(child.getStatus())
                    || WaCampaign.SCHEDULED.equals(child.getStatus())) {
                child.setStatus(WaCampaign.CANCELLED);
                child.setUpdatedAt(Instant.now());
                campaignRepo.save(child);
            }
        }
        return saved;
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

    /**
     * Every minute: fire scheduled campaigns that are due (including drip
     * steps). Each campaign is claimed with one atomic status update, so
     * overlapping sweeps or two app instances send it exactly once. A
     * campaign stuck in SENDING for 30+ minutes (crash after claim) is
     * re-driven once; recipient rows make that re-drive idempotent.
     */
    @Scheduled(fixedDelay = 60000L)
    public void sendDueCampaigns() {
        try {
            Instant now = Instant.now();
            for (WaCampaign due : campaignRepo.findByStatusAndScheduledAtLessThanEqual(
                    WaCampaign.SCHEDULED, now)) {
                if (campaignRepo.claimStatus(due.getId(), WaCampaign.SCHEDULED,
                        WaCampaign.SENDING, now) == 1) {
                    dispatchAsync(due.getId());
                }
            }
            for (WaCampaign stale : campaignRepo.findByStatusAndUpdatedAtLessThan(
                    WaCampaign.SENDING, now.minus(30, ChronoUnit.MINUTES))) {
                if (campaignRepo.claimStale(stale.getId(), WaCampaign.SENDING,
                        stale.getUpdatedAt(), now) == 1) {
                    log.warn("Re-driving stale campaign {} stuck in SENDING", stale.getId());
                    dispatchAsync(stale.getId());
                }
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
        int pending = 0;
        int processed = 0;
        boolean stoppedSpike = false;
        String lastError = null;
        for (WaCampaignRecipient recipient : recipientRepo.findByCampaignIdOrderByIdAsc(campaignId)) {
            if (!WaCampaignRecipient.QUEUED.equals(recipient.getStatus())) {
                if (WaCampaignRecipient.FAILED.equals(recipient.getStatus())) {
                    failed++;
                } else if (WaCampaignRecipient.SENDING.equals(recipient.getStatus())) {
                    // Claimed by another sender (or a crashed one): never
                    // re-send, count honestly as not finished.
                    pending++;
                } else if (!recipient.getStatus().startsWith("SKIPPED")) {
                    sent++;
                }
                continue;
            }
            if (recipientRepo.claimRecipient(recipient.getId(), WaCampaignRecipient.QUEUED,
                    WaCampaignRecipient.SENDING) == 0) {
                pending++;
                continue;
            }
            recipient.setStatus(WaCampaignRecipient.SENDING);
            if (stoppedSpike) {
                recipient.setStatus("SKIPPED_STOPPED");
                recipient.setError("Broadcast stopped: failure/block spike protection.");
                recipientRepo.save(recipient);
                continue;
            }
            Lead lead = recipient.getLeadId() == null ? null
                    : leadRepo.findById(recipient.getLeadId()).orElse(null);
            if (lead != null && perContact7dCap > 0
                    && recipientRepo.countSentToContactSince(tenant.getId(), recipient.getWaUser(),
                            Instant.now().minus(7, ChronoUnit.DAYS), campaignId) >= perContact7dCap) {
                recipient.setStatus("SKIPPED_FREQUENCY");
                recipient.setError("Frequency cap: already received " + perContact7dCap
                        + " campaigns in 7 days.");
                recipientRepo.save(recipient);
                continue;
            }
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
            processed++;
            int attempted = sent + failed;
            if (attempted >= 20 && failed > attempted * failureStopRate) {
                stoppedSpike = true;
                lastError = "Stopped: failure rate " + failed + "/" + attempted
                        + " exceeded spike threshold (possible blocks/reports).";
                log.warn("Campaign {} stopped on failure spike {}/{}", campaignId, failed, attempted);
            }
            if (batchSize > 0 && processed % batchSize == 0 && batchDelayMs > 0) {
                try { Thread.sleep(batchDelayMs); } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        campaign = campaignRepo.findById(campaignId).orElse(campaign);
        campaign.setSentAt(Instant.now());
        campaign.setRecipientCount(sent + failed);
        campaign.setEstimatedCostRm(round2(meta.rateRm(campaign.getCategory()) * sent));
        campaign.setLastError(failed == 0 ? null : trim(lastError, 500));
        campaign.setStatus(sent == 0 && failed > 0 && pending == 0 ? WaCampaign.FAILED
                : failed > 0 || pending > 0 ? WaCampaign.PARTIAL : WaCampaign.SENT);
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
        out.put("parentCampaignId", campaign.getParentCampaignId());
        out.put("dripStep", campaign.getDripStep());
        out.put("dripDelayDays", campaign.getDripDelayDays());
        out.put("confirmedBy", campaign.getConfirmedBy());
        out.put("confirmedAt", iso(campaign.getConfirmedAt()));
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
            List<Map<String, Object>> steps = new ArrayList<Map<String, Object>>();
            for (WaCampaign child : campaignRepo
                    .findByParentCampaignIdOrderByDripStepAsc(campaign.getId())) {
                Map<String, Object> step = new LinkedHashMap<String, Object>();
                step.put("id", child.getId());
                step.put("name", child.getName());
                step.put("dripStep", child.getDripStep());
                step.put("dripDelayDays", child.getDripDelayDays());
                step.put("templateName", child.getTemplateName());
                step.put("status", child.getStatus());
                step.put("scheduledAt", iso(child.getScheduledAt()));
                step.put("sentAt", iso(child.getSentAt()));
                step.put("recipientCount", child.getRecipientCount());
                step.put("estimatedCostRm", child.getEstimatedCostRm());
                steps.add(step);
            }
            out.put("dripSteps", steps);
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
        out.put("birthday", lead.getBirthday());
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
