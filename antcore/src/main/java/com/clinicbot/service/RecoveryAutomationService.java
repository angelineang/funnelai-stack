package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.CustomerCart;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.RecoverySend;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WaTemplate;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.CustomerCartRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.RecoverySendRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaTemplateRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Recovery automations (P1e) — the one home is WhatsApp Campaigns.
 *
 * Three owner-enabled kinds, each with its own delay, daily cap and
 * template: no-show recovery, abandoned enquiry (including the existing
 * Catalog abandoned-cart hook — reused, never duplicated) and review
 * request after a completed visit. Birthday and promo keep their existing
 * homes; nothing here redefines them.
 *
 * Rules, re-checked at send time for every candidate:
 *  - only explicit WhatsApp opt-in receives one; STOP/opt-out stops it;
 *  - a reply after the trigger, a new booking, or a completed visit stops
 *    no-show/abandoned follow-ups (the team/bot is already handling them);
 *  - inside WhatsApp's 24-hour window a localised free-text message sends;
 *    outside it only a Meta-APPROVED template sends, otherwise the send is
 *    blocked (counted, retried next run, never free-text);
 *  - a RecoverySend row is claimed before sending under a unique
 *    (tenant, kind, source) key, so scheduler retries never double-send;
 *  - triggers older than the lookback window are never chased, so enabling
 *    an automation does not blast old history.
 * A recovery message never confirms a booking — replies go through the
 * normal bot/team-confirm flow.
 */
@Service
public class RecoveryAutomationService {

    private static final Logger log = LoggerFactory.getLogger(RecoveryAutomationService.class);
    static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");
    static final int LOOKBACK_DAYS = 14;
    static final int MAX_ATTEMPTS = 3;

    public static final String NO_SHOW_TEMPLATE = "no_show_recovery";
    public static final String ABANDONED_TEMPLATE = "abandoned_enquiry";
    public static final String REVIEW_TEMPLATE = "review_request";

    private final TenantRepository tenantRepo;
    private final LeadRepository leadRepo;
    private final BookingRequestRepository bookingRepo;
    private final CustomerCartRepository cartRepo;
    private final RecoverySendRepository recoveryRepo;
    private final WaTemplateRepository templateRepo;
    private final MetaWhatsAppService meta;

    public RecoveryAutomationService(TenantRepository tenantRepo, LeadRepository leadRepo,
                                     BookingRequestRepository bookingRepo,
                                     CustomerCartRepository cartRepo,
                                     RecoverySendRepository recoveryRepo,
                                     WaTemplateRepository templateRepo,
                                     MetaWhatsAppService meta) {
        this.tenantRepo = tenantRepo;
        this.leadRepo = leadRepo;
        this.bookingRepo = bookingRepo;
        this.cartRepo = cartRepo;
        this.recoveryRepo = recoveryRepo;
        this.templateRepo = templateRepo;
        this.meta = meta;
    }

    // ---------- settings (owner enable / delay / cap / template) ----------

    static class KindConfig {
        final String kind;
        final boolean enabled;
        final int delayHours;
        final int dailyCap;
        final String templateName;
        KindConfig(String kind, boolean enabled, int delayHours, int dailyCap, String templateName) {
            this.kind = kind; this.enabled = enabled; this.delayHours = delayHours;
            this.dailyCap = dailyCap; this.templateName = templateName;
        }
    }

    static KindConfig configOf(Tenant tenant, String kind) {
        if (RecoverySend.KIND_NO_SHOW.equals(kind)) {
            return new KindConfig(kind, Boolean.TRUE.equals(tenant.getRecoveryNoShowEnabled()),
                    clamp(tenant.getRecoveryNoShowDelayHours(), 2, 0, 720),
                    clamp(tenant.getRecoveryNoShowDailyCap(), 50, 1, 500),
                    nameOr(tenant.getRecoveryNoShowTemplateName(), NO_SHOW_TEMPLATE));
        }
        if (RecoverySend.KIND_ABANDONED.equals(kind)) {
            return new KindConfig(kind, Boolean.TRUE.equals(tenant.getRecoveryAbandonedEnabled()),
                    clamp(tenant.getRecoveryAbandonedDelayHours(), 24, 1, 720),
                    clamp(tenant.getRecoveryAbandonedDailyCap(), 50, 1, 500),
                    nameOr(tenant.getRecoveryAbandonedTemplateName(), ABANDONED_TEMPLATE));
        }
        return new KindConfig(kind, Boolean.TRUE.equals(tenant.getRecoveryReviewEnabled()),
                clamp(tenant.getRecoveryReviewDelayHours(), 24, 0, 720),
                clamp(tenant.getRecoveryReviewDailyCap(), 50, 1, 500),
                nameOr(tenant.getRecoveryReviewTemplateName(), REVIEW_TEMPLATE));
    }

    private static int clamp(Integer value, int fallback, int min, int max) {
        return value == null ? fallback : Math.max(min, Math.min(max, value.intValue()));
    }

    private static String nameOr(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }

    public Map<String, Object> view(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        for (String kind : new String[]{RecoverySend.KIND_NO_SHOW,
                RecoverySend.KIND_ABANDONED, RecoverySend.KIND_REVIEW}) {
            KindConfig cfg = configOf(tenant, kind);
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("enabled", cfg.enabled);
            row.put("delayHours", cfg.delayHours);
            row.put("dailyCap", cfg.dailyCap);
            row.put("templateName", cfg.templateName);
            WaTemplate template = approvedTemplate(tenant, cfg.templateName);
            row.put("templateApproved", template != null);
            row.put("templateStatus", templateStatus(tenant, cfg.templateName));
            out.put(kind, row);
        }
        out.put("reviewUrl", tenant.getRecoveryReviewUrl());
        out.put("lastRunAt", tenant.getRecoveryLastRunAt() == null
                ? null : tenant.getRecoveryLastRunAt().toString());
        out.put("lastError", tenant.getRecoveryLastError());
        List<BookingRequest> bookings = bookingRepo.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        Map<Long, Lead> leadsById = new HashMap<Long, Lead>();
        for (Lead lead : leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            leadsById.put(lead.getId(), lead);
        }
        out.put("history", history(tenant, bookings, leadsById));
        out.put("results", results(tenant, bookings, leadsById));
        return out;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> updateSettings(Tenant tenant, Map<String, Object> body) {
        if (body == null) {
            return view(tenant);
        }
        for (String kind : new String[]{RecoverySend.KIND_NO_SHOW,
                RecoverySend.KIND_ABANDONED, RecoverySend.KIND_REVIEW}) {
            Object raw = body.get(kind);
            if (!(raw instanceof Map)) {
                continue;
            }
            Map<String, Object> row = (Map<String, Object>) raw;
            Boolean enabled = row.containsKey("enabled")
                    ? Boolean.valueOf(Boolean.TRUE.equals(row.get("enabled"))) : null;
            Integer delay = row.containsKey("delayHours") ? parseInt(row.get("delayHours")) : null;
            Integer cap = row.containsKey("dailyCap") ? parseInt(row.get("dailyCap")) : null;
            String template = row.containsKey("templateName")
                    ? emptyToNull(text(row.get("templateName"))) : null;
            boolean templateSet = row.containsKey("templateName");
            if (RecoverySend.KIND_NO_SHOW.equals(kind)) {
                if (enabled != null) tenant.setRecoveryNoShowEnabled(enabled);
                if (delay != null) tenant.setRecoveryNoShowDelayHours(clamp(delay, 2, 0, 720));
                if (cap != null) tenant.setRecoveryNoShowDailyCap(clamp(cap, 50, 1, 500));
                if (templateSet) tenant.setRecoveryNoShowTemplateName(template);
            } else if (RecoverySend.KIND_ABANDONED.equals(kind)) {
                if (enabled != null) tenant.setRecoveryAbandonedEnabled(enabled);
                if (delay != null) tenant.setRecoveryAbandonedDelayHours(clamp(delay, 24, 1, 720));
                if (cap != null) tenant.setRecoveryAbandonedDailyCap(clamp(cap, 50, 1, 500));
                if (templateSet) tenant.setRecoveryAbandonedTemplateName(template);
            } else {
                if (enabled != null) tenant.setRecoveryReviewEnabled(enabled);
                if (delay != null) tenant.setRecoveryReviewDelayHours(clamp(delay, 24, 0, 720));
                if (cap != null) tenant.setRecoveryReviewDailyCap(clamp(cap, 50, 1, 500));
                if (templateSet) tenant.setRecoveryReviewTemplateName(template);
            }
        }
        if (body.containsKey("reviewUrl")) {
            String url = emptyToNull(text(body.get("reviewUrl")));
            if (url != null && !url.startsWith("https://") && !url.startsWith("http://")) {
                throw new IllegalArgumentException("Review link must start with https://");
            }
            tenant.setRecoveryReviewUrl(url);
        }
        tenantRepo.save(tenant);
        return view(tenant);
    }

    // ---------- history / results ----------

    private List<Map<String, Object>> history(Tenant tenant, List<BookingRequest> bookings,
                                              Map<Long, Lead> leadsById) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (RecoverySend row : recoveryRepo.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (out.size() >= 50) {
                break;
            }
            Map<String, Object> view = new LinkedHashMap<String, Object>();
            view.put("id", row.getId());
            view.put("kind", row.getKind());
            view.put("status", row.getStatus());
            view.put("customerName", row.getCustomerName());
            view.put("channel", row.getChannel());
            view.put("templateName", row.getTemplateName());
            view.put("triggerAt", iso(row.getTriggerAt()));
            view.put("sentAt", iso(row.getSentAt()));
            view.put("createdAt", iso(row.getCreatedAt()));
            view.put("error", row.getError());
            view.put("result", resultOf(row, leadsById.get(row.getLeadId()), bookings));
            out.add(view);
        }
        return out;
    }

    /** Real outcome after a sent recovery message, read from live records. */
    static String resultOf(RecoverySend row, Lead lead, List<BookingRequest> bookings) {
        if (!RecoverySend.SENT.equals(row.getStatus()) || row.getSentAt() == null) {
            return null;
        }
        for (BookingRequest booking : bookings) {
            boolean same = lead != null ? sameCustomer(lead, booking)
                    : (row.getLeadId() != null && row.getLeadId().equals(booking.getLeadId()));
            if (same && booking.getCreatedAt() != null
                    && booking.getCreatedAt().isAfter(row.getSentAt())
                    && !BookingRequest.SUPERSEDED.equals(booking.getStatus())
                    && !BookingRequest.CANCELLED.equals(booking.getStatus())
                    && !BookingRequest.REJECTED.equals(booking.getStatus())
                    && !BookingRequest.EXPIRED.equals(booking.getStatus())) {
                return BookingRequest.COMPLETED.equals(booking.getStatus()) ? "completed" : "booked";
            }
        }
        if (lead != null && lead.getLastMessageAt() != null
                && lead.getLastMessageAt().isAfter(row.getSentAt())) {
            return "replied";
        }
        return "no_response_yet";
    }

    private Map<String, Object> results(Tenant tenant, List<BookingRequest> bookings,
                                        Map<Long, Lead> leadsById) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        for (String kind : new String[]{RecoverySend.KIND_NO_SHOW,
                RecoverySend.KIND_ABANDONED, RecoverySend.KIND_REVIEW}) {
            Map<String, Object> counts = new LinkedHashMap<String, Object>();
            counts.put("sent", 0); counts.put("replied", 0); counts.put("booked", 0);
            counts.put("completed", 0); counts.put("stopped", 0); counts.put("failed", 0);
            out.put(kind, counts);
        }
        for (RecoverySend row : recoveryRepo.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            Object raw = out.get(row.getKind());
            if (!(raw instanceof Map)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> counts = (Map<String, Object>) raw;
            if (RecoverySend.SENT.equals(row.getStatus())) {
                bump(counts, "sent");
                String result = resultOf(row, leadsById.get(row.getLeadId()), bookings);
                if ("replied".equals(result) || "booked".equals(result)
                        || "completed".equals(result)) {
                    bump(counts, result);
                }
            } else if (row.getStatus() != null
                    && row.getStatus().startsWith(RecoverySend.STOPPED_PREFIX)) {
                bump(counts, "stopped");
            } else if (RecoverySend.FAILED.equals(row.getStatus())) {
                bump(counts, "failed");
            }
        }
        return out;
    }

    private static void bump(Map<String, Object> counts, String key) {
        counts.put(key, Integer.valueOf(((Number) counts.get(key)).intValue() + 1));
    }

    // ---------- scheduler ----------

    @Scheduled(fixedDelay = 900000L, initialDelay = 300000L)
    public void runScheduled() {
        for (Tenant tenant : tenantRepo.findAll()) {
            if (tenant.isRemoved() || !anyEnabled(tenant)) {
                continue;
            }
            try {
                run(tenant, Instant.now());
            } catch (RuntimeException ex) {
                log.warn("Recovery automation failed tenant={}: {}",
                        tenant.getCode(), ex.getMessage());
            }
        }
    }

    static boolean anyEnabled(Tenant tenant) {
        return Boolean.TRUE.equals(tenant.getRecoveryNoShowEnabled())
                || Boolean.TRUE.equals(tenant.getRecoveryAbandonedEnabled())
                || Boolean.TRUE.equals(tenant.getRecoveryReviewEnabled());
    }

    // ---------- run ----------

    static class Candidate {
        String kind; String sourceKey; Lead lead; Instant triggerAt; String detail;
        Long bookingId; Long cartId; String preStop;
    }

    public Map<String, Object> run(Tenant tenant, Instant now) {
        List<Lead> leads = leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        List<BookingRequest> bookings = bookingRepo.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
        List<CustomerCart> carts = cartRepo.findByTenantIdOrderByUpdatedAtDesc(tenant.getId());
        Map<String, Object> totals = new LinkedHashMap<String, Object>();
        totals.put("sent", 0); totals.put("stopped", 0); totals.put("blockedTemplate", 0);
        totals.put("capped", 0); totals.put("skipped", 0); totals.put("failed", 0);
        Map<String, Object> perKind = new LinkedHashMap<String, Object>();
        StringBuilder errors = new StringBuilder();

        for (String kind : new String[]{RecoverySend.KIND_NO_SHOW,
                RecoverySend.KIND_ABANDONED, RecoverySend.KIND_REVIEW}) {
            KindConfig cfg = configOf(tenant, kind);
            Map<String, Object> counts = new LinkedHashMap<String, Object>();
            counts.put("enabled", cfg.enabled);
            counts.put("sent", 0); counts.put("stopped", 0); counts.put("blockedTemplate", 0);
            counts.put("capped", 0); counts.put("skipped", 0); counts.put("failed", 0);
            perKind.put(kind, counts);
            if (!cfg.enabled) {
                continue;
            }
            List<Candidate> candidates = candidates(tenant, cfg, now, leads, bookings, carts);
            Instant dayStart = LocalDate.now(KL).atStartOfDay(KL).toInstant();
            long sentToday = recoveryRepo.countByTenantIdAndKindAndStatusAndSentAtGreaterThanEqual(
                    tenant.getId(), kind, RecoverySend.SENT, dayStart);
            for (Candidate candidate : candidates) {
                // Daily cap = already sent today (repo) + sent in this run.
                process(tenant, cfg, candidate, now, bookings, counts, totals,
                        sentToday + ((Number) counts.get("sent")).longValue(), errors);
            }
        }
        tenant.setRecoveryLastRunAt(now);
        tenant.setRecoveryLastError(errors.length() == 0 ? null : errors.toString().trim());
        tenantRepo.save(tenant);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.putAll(totals);
        out.put("perKind", perKind);
        out.put("error", tenant.getRecoveryLastError());
        out.put("recovery", view(tenant));
        return out;
    }

    private void process(Tenant tenant, KindConfig cfg, Candidate candidate, Instant now,
                         List<BookingRequest> bookings, Map<String, Object> counts,
                         Map<String, Object> totals, long sentTodayAtStart,
                         StringBuilder errors) {
        RecoverySend existing = recoveryRepo
                .findByTenantIdAndKindAndSourceKey(tenant.getId(), cfg.kind, candidate.sourceKey)
                .orElse(null);
        if (existing != null) {
            if (RecoverySend.SENT.equals(existing.getStatus())
                    || (existing.getStatus() != null
                            && existing.getStatus().startsWith(RecoverySend.STOPPED_PREFIX))) {
                bump(counts, "skipped"); bump(totals, "skipped");
                return;
            }
            if (RecoverySend.SENDING.equals(existing.getStatus())
                    && existing.getUpdatedAt() != null
                    && existing.getUpdatedAt().isAfter(now.minus(1, ChronoUnit.HOURS))) {
                bump(counts, "skipped"); bump(totals, "skipped");
                return;
            }
            if (RecoverySend.FAILED.equals(existing.getStatus())
                    && existing.getAttempts() != null
                    && existing.getAttempts().intValue() >= MAX_ATTEMPTS) {
                bump(counts, "skipped"); bump(totals, "skipped");
                return;
            }
        }
        Lead lead = candidate.lead;
        if (lead == null || CampaignService.phoneFor(lead) == null) {
            bump(counts, "skipped"); bump(totals, "skipped");
            return;
        }
        String stop = candidate.preStop != null ? candidate.preStop
                : stopReason(cfg.kind, candidate, lead, bookings);
        if (stop != null) {
            if ("UNKNOWN_OPT_IN".equals(stop)) {
                // May opt in later inside the lookback window — no terminal row.
                bump(counts, "skipped"); bump(totals, "skipped");
                return;
            }
            saveRow(tenant, cfg, candidate, existing, "STOPPED_" + stop, null, null, now);
            bump(counts, "stopped"); bump(totals, "stopped");
            return;
        }
        long sentToday = sentTodayAtStart;
        if (sentToday >= cfg.dailyCap) {
            bump(counts, "capped"); bump(totals, "capped");
            return;
        }
        boolean inside24h = lead.getLastMessageAt() != null
                && !lead.getLastMessageAt().isBefore(now.minus(24, ChronoUnit.HOURS));
        WaTemplate template = inside24h ? null : approvedTemplate(tenant, cfg.templateName);
        if (!inside24h && template == null) {
            bump(counts, "blockedTemplate"); bump(totals, "blockedTemplate");
            String status = templateStatus(tenant, cfg.templateName);
            appendError(errors, cfg.kind + " template \"" + cfg.templateName
                    + "\" is not approved yet"
                    + (status == null ? " (create starter templates, then sync)"
                            : " (Meta status: " + status + ")")
                    + " — outside-24h messages were not sent.");
            return;
        }
        // Claim first: the unique row exists before any message goes out.
        RecoverySend row = saveRow(tenant, cfg, candidate, existing,
                RecoverySend.SENDING, null, null, now);
        try {
            String phone = CampaignService.phoneFor(lead);
            String phoneNumberId = tenant.getMetaPhoneNumberId() != null
                    && !tenant.getMetaPhoneNumberId().trim().isEmpty()
                    ? tenant.getMetaPhoneNumberId().trim() : tenant.getWhatsappFrom();
            if (inside24h) {
                meta.sendText(phoneNumberId, phone, freeText(tenant, cfg.kind, lead, candidate));
                row.setChannel("FREE_TEXT");
                row.setTemplateName(null);
            } else {
                List<String> variables = new ArrayList<String>();
                int vars = WaTemplate.countVariables(template.getBodyText());
                String[] values = {displayName(lead), tenant.getName(),
                        detailOf(tenant, cfg.kind, candidate)};
                for (int i = 0; i < vars; i++) {
                    variables.add(values[Math.min(i, values.length - 1)]);
                }
                meta.sendTemplate(phoneNumberId, phone, template.getName(),
                        template.getLanguage(), variables);
                row.setChannel("TEMPLATE");
                row.setTemplateName(template.getName());
            }
            row.setStatus(RecoverySend.SENT);
            row.setSentAt(now);
            row.setError(null);
            row.setUpdatedAt(now);
            recoveryRepo.save(row);
            bump(counts, "sent"); bump(totals, "sent");
        } catch (RuntimeException ex) {
            row.setStatus(RecoverySend.FAILED);
            row.setError(ex.getMessage());
            row.setUpdatedAt(now);
            recoveryRepo.save(row);
            bump(counts, "failed"); bump(totals, "failed");
            appendError(errors, cfg.kind + " send failed: " + ex.getMessage());
            log.warn("Recovery send failed tenant={} kind={} source={}: {}",
                    tenant.getCode(), cfg.kind, candidate.sourceKey, ex.getMessage());
        }
    }

    private RecoverySend saveRow(Tenant tenant, KindConfig cfg, Candidate candidate,
                                 RecoverySend existing, String status, String channel,
                                 String templateName, Instant now) {
        RecoverySend row = existing == null ? new RecoverySend() : existing;
        row.setTenantId(tenant.getId());
        row.setKind(cfg.kind);
        row.setSourceKey(candidate.sourceKey);
        row.setLeadId(candidate.lead == null ? null : candidate.lead.getId());
        row.setBookingId(candidate.bookingId);
        row.setCartId(candidate.cartId);
        row.setCustomerName(candidate.lead == null ? null : candidate.lead.getName());
        row.setStatus(status);
        row.setChannel(channel);
        row.setTemplateName(templateName);
        row.setTriggerAt(candidate.triggerAt);
        row.setAttempts(Integer.valueOf(
                (row.getAttempts() == null ? 0 : row.getAttempts().intValue())
                        + (RecoverySend.SENDING.equals(status) ? 1 : 0)));
        row.setUpdatedAt(now);
        return recoveryRepo.save(row);
    }

    // ---------- candidates & stop rules ----------

    List<Candidate> candidates(Tenant tenant, KindConfig cfg, Instant now,
                               List<Lead> leads, List<BookingRequest> bookings,
                               List<CustomerCart> carts) {
        List<Candidate> out = new ArrayList<Candidate>();
        Instant earliest = now.minus(LOOKBACK_DAYS, ChronoUnit.DAYS);
        if (RecoverySend.KIND_NO_SHOW.equals(cfg.kind)
                || RecoverySend.KIND_REVIEW.equals(cfg.kind)) {
            String wanted = RecoverySend.KIND_NO_SHOW.equals(cfg.kind)
                    ? BookingRequest.NO_SHOW : BookingRequest.COMPLETED;
            for (BookingRequest booking : bookings) {
                if (!wanted.equals(booking.getStatus())) {
                    continue;
                }
                Instant trigger = triggerOf(booking);
                if (trigger == null || trigger.isBefore(earliest)
                        || trigger.plus(cfg.delayHours, ChronoUnit.HOURS).isAfter(now)) {
                    continue;
                }
                Candidate candidate = new Candidate();
                candidate.kind = cfg.kind;
                candidate.sourceKey = "booking:" + booking.getId();
                candidate.lead = leadForBooking(booking, leads);
                candidate.triggerAt = trigger;
                candidate.bookingId = booking.getId();
                candidate.detail = booking.getTreatment();
                out.add(candidate);
            }
        } else {
            // Abandoned carts first: reuse the Catalog recovery hook as-is.
            Set<Long> cartLeadIds = new HashSet<Long>();
            for (CustomerCart cart : carts) {
                if (!CustomerCart.ABANDONED.equals(cart.getStatus())
                        || cart.getRecoveryHookAt() == null
                        || cart.getRecoveryHookAt().isBefore(earliest)
                        || cart.getRecoveryHookAt().isAfter(now)) {
                    continue;
                }
                Candidate candidate = new Candidate();
                candidate.kind = cfg.kind;
                candidate.sourceKey = "cart:" + cart.getId();
                candidate.lead = leadForCart(cart, leads);
                candidate.triggerAt = cart.getRecoveryHookAt();
                candidate.cartId = cart.getId();
                candidate.detail = "cart";
                out.add(candidate);
                if (candidate.lead != null) {
                    cartLeadIds.add(candidate.lead.getId());
                }
            }
            // Abandoned enquiries: asked, went silent, never booked.
            for (Lead lead : leads) {
                if (lead.getLastMessageAt() == null || lead.isConverted() || lead.isHandover()
                        || cartLeadIds.contains(lead.getId())) {
                    continue;
                }
                Instant trigger = lead.getLastMessageAt();
                if (trigger.isBefore(earliest)
                        || trigger.plus(cfg.delayHours, ChronoUnit.HOURS).isAfter(now)) {
                    continue;
                }
                if (hasLiveBooking(lead, bookings)) {
                    continue;
                }
                Candidate candidate = new Candidate();
                candidate.kind = cfg.kind;
                candidate.sourceKey = "lead:" + lead.getId() + ":"
                        + trigger.getEpochSecond();
                candidate.lead = lead;
                candidate.triggerAt = trigger;
                candidate.detail = lead.getInterestTreatment();
                out.add(candidate);
            }
        }
        Collections.sort(out, new Comparator<Candidate>() {
            public int compare(Candidate a, Candidate b) {
                return a.triggerAt.compareTo(b.triggerAt);
            }
        });
        return out;
    }

    private static Instant triggerOf(BookingRequest booking) {
        if (booking.getSlotEnd() != null) return booking.getSlotEnd();
        if (booking.getSlotStart() != null) return booking.getSlotStart();
        return booking.getCreatedAt();
    }

    private static boolean hasLiveBooking(Lead lead, List<BookingRequest> bookings) {
        for (BookingRequest booking : bookings) {
            if (!sameCustomer(lead, booking)) {
                continue;
            }
            String status = booking.getStatus();
            if (BookingRequest.COLLECTING.equals(status)
                    || BookingRequest.SENT_TO_RECEPTIONIST.equals(status)
                    || BookingRequest.CONFIRMED.equals(status)
                    || BookingRequest.COMPLETED.equals(status)
                    || BookingRequest.NO_SHOW.equals(status)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Stop reason at send time, or null to send. UNKNOWN_OPT_IN is not
     * terminal. Review requests are not stopped by a later booking — the
     * completed visit still happened — but reply/opt-out stop everything.
     */
    static String stopReason(String kind, Candidate candidate, Lead lead,
                             List<BookingRequest> bookings) {
        if (Boolean.FALSE.equals(lead.getWaOptIn())) {
            return "OPT_OUT";
        }
        if (!Boolean.TRUE.equals(lead.getWaOptIn())) {
            return "UNKNOWN_OPT_IN";
        }
        if (lead.isHandover()) {
            return "HANDOVER";
        }
        boolean enquiry = candidate.sourceKey != null
                && candidate.sourceKey.startsWith("lead:");
        if (!enquiry && lead.getLastMessageAt() != null && candidate.triggerAt != null
                && lead.getLastMessageAt().isAfter(candidate.triggerAt)) {
            return "REPLIED";
        }
        if (RecoverySend.KIND_REVIEW.equals(kind)) {
            return null;
        }
        for (BookingRequest booking : bookings) {
            if (candidate.bookingId != null && candidate.bookingId.equals(booking.getId())) {
                continue;
            }
            if (!sameCustomer(lead, booking) || booking.getCreatedAt() == null
                    || candidate.triggerAt == null
                    || !booking.getCreatedAt().isAfter(candidate.triggerAt)) {
                continue;
            }
            String status = booking.getStatus();
            if (BookingRequest.COMPLETED.equals(status)) {
                return "COMPLETED";
            }
            if (BookingRequest.COLLECTING.equals(status)
                    || BookingRequest.SENT_TO_RECEPTIONIST.equals(status)
                    || BookingRequest.CONFIRMED.equals(status)) {
                return "BOOKED";
            }
        }
        return null;
    }

    static boolean sameCustomer(Lead lead, BookingRequest booking) {
        if (lead.getId() != null && lead.getId().equals(booking.getLeadId())) {
            return true;
        }
        String phone = CampaignService.phoneFor(lead);
        if (phone == null) {
            return false;
        }
        return phone.equals(digits(booking.getPhone()))
                || phone.equals(digits(booking.getWaUser()));
    }

    private static Lead leadForBooking(BookingRequest booking, List<Lead> leads) {
        for (Lead lead : leads) {
            if (booking.getLeadId() != null && booking.getLeadId().equals(lead.getId())) {
                return lead;
            }
        }
        for (Lead lead : leads) {
            if (sameCustomer(lead, booking)) {
                return lead;
            }
        }
        return null;
    }

    private static Lead leadForCart(CustomerCart cart, List<Lead> leads) {
        for (Lead lead : leads) {
            if (cart.getLeadId() != null && cart.getLeadId().equals(lead.getId())) {
                return lead;
            }
        }
        for (Lead lead : leads) {
            if (cart.getWaUser() != null && cart.getWaUser().equals(lead.getWaUser())) {
                return lead;
            }
        }
        return null;
    }

    // ---------- message text (EN / MS / ZH by tenant locale) ----------

    static String localeOf(Tenant tenant) {
        String locale = tenant.getLocale() == null ? "en" : tenant.getLocale().trim().toLowerCase();
        if (locale.startsWith("ms") || locale.startsWith("bm")) return "ms";
        if (locale.startsWith("zh")) return "zh_CN";
        return "en";
    }

    private String detailOf(Tenant tenant, String kind, Candidate candidate) {
        if (RecoverySend.KIND_REVIEW.equals(kind)) {
            return tenant.getRecoveryReviewUrl() == null
                    || tenant.getRecoveryReviewUrl().trim().isEmpty()
                    ? tenant.getName() : tenant.getRecoveryReviewUrl().trim();
        }
        if (candidate.detail != null && !candidate.detail.trim().isEmpty()
                && !"cart".equals(candidate.detail)) {
            return candidate.detail.trim();
        }
        return tenant.getName();
    }

    static String freeText(Tenant tenant, String kind, Lead lead, Candidate candidate) {
        String name = displayName(lead);
        String business = tenant.getName();
        String locale = localeOf(tenant);
        if (RecoverySend.KIND_NO_SHOW.equals(kind)) {
            if ("ms".equals(locale)) {
                return "Hai " + name + ", kami perasan anda tidak dapat hadir ke temujanji di "
                        + business + ". Tiada masalah — balas di sini dan pasukan kami akan "
                        + "bantu anda tempah masa baharu. Balas STOP untuk berhenti.";
            }
            if ("zh_CN".equals(locale)) {
                return "您好 " + name + "，我们留意到您未能出席在 " + business
                        + " 的预约。没关系 — 直接回复这里，我们的团队会帮您重新安排时间。回复 STOP 退订。";
            }
            return "Hi " + name + ", we noticed you could not make your appointment at "
                    + business + ". No worries — reply here and our team will help you "
                    + "rebook. Reply STOP to opt out.";
        }
        if (RecoverySend.KIND_REVIEW.equals(kind)) {
            String url = tenant.getRecoveryReviewUrl() == null
                    || tenant.getRecoveryReviewUrl().trim().isEmpty()
                    ? "" : " " + tenant.getRecoveryReviewUrl().trim();
            if ("ms".equals(locale)) {
                return "Hai " + name + ", terima kasih kerana melawat " + business
                        + ". Jika anda berpuas hati, kami amat menghargai ulasan anda:" + url
                        + " Balas STOP untuk berhenti.";
            }
            if ("zh_CN".equals(locale)) {
                return "您好 " + name + "，感谢您光临 " + business
                        + "。如果您满意我们的服务，欢迎留下评价：" + url + " 回复 STOP 退订。";
            }
            return "Hi " + name + ", thank you for visiting " + business
                    + ". If you were happy with your visit, we would really appreciate "
                    + "a review:" + url + " Reply STOP to opt out.";
        }
        boolean cart = candidate != null && candidate.cartId != null;
        if ("ms".equals(locale)) {
            return cart
                    ? "Hai " + name + ", troli anda di " + business
                            + " masih disimpan. Balas di sini dan pasukan kami akan bantu "
                            + "anda selesaikan pesanan. Balas STOP untuk berhenti."
                    : "Hai " + name + ", terima kasih kerana bertanya di " + business
                            + ". Masih berminat? Balas di sini dan pasukan kami akan bantu "
                            + "anda membuat tempahan. Balas STOP untuk berhenti.";
        }
        if ("zh_CN".equals(locale)) {
            return cart
                    ? "您好 " + name + "，您在 " + business
                            + " 的购物车还保留着。回复这里，我们的团队会帮您完成订单。回复 STOP 退订。"
                    : "您好 " + name + "，感谢您咨询 " + business
                            + "。还感兴趣吗？回复这里，我们的团队会帮您预约。回复 STOP 退订。";
        }
        return cart
                ? "Hi " + name + ", your cart at " + business + " is still saved. "
                        + "Reply here and our team will help you finish your order. "
                        + "Reply STOP to opt out."
                : "Hi " + name + ", thanks for enquiring at " + business
                        + ". Still interested? Reply here and our team will help you book. "
                        + "Reply STOP to opt out.";
    }

    private static String displayName(Lead lead) {
        return lead.getName() == null || lead.getName().trim().isEmpty()
                ? "there" : lead.getName().trim();
    }

    // ---------- templates ----------

    WaTemplate approvedTemplate(Tenant tenant, String name) {
        String wantedLang = localeOf(tenant);
        WaTemplate fallback = null;
        for (WaTemplate template : templateRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (!name.equalsIgnoreCase(String.valueOf(template.getName()))
                    || !template.isApproved()) {
                continue;
            }
            if (wantedLang.equalsIgnoreCase(String.valueOf(template.getLanguage()))) {
                return template;
            }
            if ("en".equalsIgnoreCase(String.valueOf(template.getLanguage()))
                    || fallback == null) {
                fallback = template;
            }
        }
        return fallback;
    }

    private String templateStatus(Tenant tenant, String name) {
        String status = null;
        for (WaTemplate template : templateRepo.findByTenantIdOrderByNameAsc(tenant.getId())) {
            if (name.equalsIgnoreCase(String.valueOf(template.getName()))) {
                if (template.isApproved()) {
                    return WaTemplate.APPROVED;
                }
                status = String.valueOf(template.getStatus()).toUpperCase();
            }
        }
        return status;
    }

    // ---------- helpers ----------

    private static void appendError(StringBuilder errors, String message) {
        if (errors.indexOf(message) < 0) {
            if (errors.length() > 0) errors.append(' ');
            errors.append(message);
        }
    }

    private static String digits(String value) {
        return value == null ? "" : value.replaceAll("[^0-9]", "");
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String emptyToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private static Integer parseInt(Object value) {
        try {
            return Integer.valueOf(String.valueOf(value).trim().replaceAll("\\.0$", ""));
        } catch (Exception ex) {
            return null;
        }
    }

    private static String iso(Instant instant) {
        return instant == null ? null : instant.toString();
    }
}
