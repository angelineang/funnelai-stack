package com.clinicbot.controller;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CompanyChannel;
import com.clinicbot.domain.FunnelEvent;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.LoyaltyStamp;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.VideoJob;
import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.CompanyChannelRepository;
import com.clinicbot.repository.FunnelEventRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.LoyaltyStampRepository;
import com.clinicbot.repository.SocialPostRepository;
import com.clinicbot.repository.VideoJobRepository;
import com.clinicbot.service.ConversationService;
import com.clinicbot.service.CustomerPaymentService;
import com.clinicbot.service.CustomerMessageService;
import com.clinicbot.service.FunnelTrackingService;
import com.clinicbot.service.GoogleSearchConsoleService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PushNotificationService;
import com.clinicbot.service.TenantService;
import com.clinicbot.service.WhatsAppInboundService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.clinicbot.util.SensitiveIds;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api")
public class CompanyController {

    private static final Logger log = LoggerFactory.getLogger(CompanyController.class);
    /** Booking backfill runs in background, never inside the dashboard request. */
    private static final java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.atomic.AtomicBoolean> ENSURING =
            new java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.atomic.AtomicBoolean>();

    private final PortalAuthService portalAuthService;
    private final TenantService tenantService;
    private final LeadRepository leadRepository;
    private final ChatLogRepository chatLogRepository;
    private final FunnelTrackingService funnelTrackingService;
    private final ConversationService conversationService;
    private final SocialPostRepository socialPostRepository;
    private final FunnelEventRepository funnelEventRepository;
    private final CompanyChannelRepository companyChannelRepository;
    private final GoogleSearchConsoleService googleSearchConsoleService;
    private final WhatsAppInboundService whatsAppInboundService;
    private final BookingRequestRepository bookingRequestRepository;
    private com.clinicbot.service.BookingExpiryService bookingExpiryService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBookingExpiryService(com.clinicbot.service.BookingExpiryService bookingExpiryService) {
        this.bookingExpiryService = bookingExpiryService;
    }
    private final LoyaltyStampRepository loyaltyStampRepository;
    private final VideoJobRepository videoJobRepository;
    private CustomerPaymentService customerPaymentService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCustomerPaymentService(CustomerPaymentService customerPaymentService) {
        this.customerPaymentService = customerPaymentService;
    }

    public CompanyController(PortalAuthService portalAuthService,
                             TenantService tenantService,
                             LeadRepository leadRepository,
                             ChatLogRepository chatLogRepository,
                             FunnelTrackingService funnelTrackingService,
                             ConversationService conversationService,
                             SocialPostRepository socialPostRepository,
                             FunnelEventRepository funnelEventRepository,
                             CompanyChannelRepository companyChannelRepository,
                             GoogleSearchConsoleService googleSearchConsoleService,
                             WhatsAppInboundService whatsAppInboundService,
                             BookingRequestRepository bookingRequestRepository,
                             LoyaltyStampRepository loyaltyStampRepository,
                             VideoJobRepository videoJobRepository) {
        this.portalAuthService = portalAuthService;
        this.tenantService = tenantService;
        this.leadRepository = leadRepository;
        this.chatLogRepository = chatLogRepository;
        this.funnelTrackingService = funnelTrackingService;
        this.conversationService = conversationService;
        this.socialPostRepository = socialPostRepository;
        this.funnelEventRepository = funnelEventRepository;
        this.companyChannelRepository = companyChannelRepository;
        this.googleSearchConsoleService = googleSearchConsoleService;
        this.whatsAppInboundService = whatsAppInboundService;
        this.bookingRequestRepository = bookingRequestRepository;
        this.loyaltyStampRepository = loyaltyStampRepository;
        this.videoJobRepository = videoJobRepository;
    }

    @GetMapping("/leads/{tenantCode}")
    public Map<String, Object> leads(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        // One prospect per conversation: duplicate lead rows for the same
        // waUser made CRM count a chat Chatbot grouped into one session
        // (CRM WhatsApp 6 vs Chatbot 5). Newest lead per waUser wins.
        java.util.Set<String> seenWa = new java.util.HashSet<String>();
        for (Lead lead : leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId())) {
            String wa = lead.getWaUser();
            if (wa != null && !wa.trim().isEmpty() && !seenWa.add(wa)) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>(LeadViews.lead(lead));
            // Chatbot merges this list into sessions: hasChat lets a prospect
            // with a real conversation show even when its key is a comment/
            // form key, and chatKey is the identity its chat rows live under.
            String chatKey = wa != null && !wa.trim().isEmpty() ? wa
                    : (lead.getPhone() != null && !lead.getPhone().trim().isEmpty()
                            ? lead.getPhone().trim() : "");
            boolean hasChat = !chatKey.isEmpty()
                    && chatLogRepository.existsByTenantIdAndWaUser(tenant.getId(), chatKey);
            // Username customers: rows may live under the BSUID while the
            // lead session key differs (or vice versa). Point Chatbot at
            // the key that actually has the thread, never an empty one.
            String bsuid = lead.getWaBsuid() == null ? "" : lead.getWaBsuid().trim();
            if (!hasChat && !bsuid.isEmpty() && !bsuid.equals(chatKey)
                    && chatLogRepository.existsByTenantIdAndWaUser(tenant.getId(), bsuid)) {
                chatKey = bsuid;
                hasChat = true;
            }
            row.put("chatKey", chatKey);
            row.put("hasChat", Boolean.valueOf(hasChat));
            BookingRequest booking = conversationService.latestBooking(tenant, lead.getWaUser());
            if (booking != null) {
                Map<String, Object> bookingRow = LeadViews.booking(booking);
                bookingRow.put("slotLabel", conversationService.bookedSlotLabel(booking));
                row.put("booking", bookingRow);
            }
            rows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("leads", rows);
        return out;
    }

    @GetMapping("/dashboard/{tenantCode}")
    public Map<String, Object> dashboard(@RequestHeader(value = "Authorization", required = false) String authorization,
                                         @PathVariable String tenantCode) {
        long dashboardStarted = System.currentTimeMillis();
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        // Booking backfill is a write scan; run it in the background (CRM also
        // runs it) so this GET only reads DB rows and returns fast. No Graph
        // or sync work ever runs inline in the dashboard request.
        ensureListedBookingsAsync(tenant);
        List<Lead> leads = leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        Instant serverNow = Instant.now();
        conversationService.expireAgentSessions(tenant.getId(), leads, serverNow);
        long chatCount = chatLogRepository.countByTenantId(tenant.getId());
        ZoneId zone = ZoneId.of("Asia/Kuala_Lumpur");
        Instant startOfToday = LocalDate.now(zone).atStartOfDay(zone).toInstant();
        Instant endOfToday = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant();
        long aiActionsToday = chatLogRepository
                .countByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(tenant.getId(), startOfToday, endOfToday);
        Map<String, Object> funnel = funnelTrackingService.summary(tenant.getId(), tenant.getLocale());
        // "Requested a booking" is the CRM waiting list, not funnel BOOKING
        // events: same BookingRequest rows, same waiting statuses, so the
        // dashboard count/list and CRM Booking requests always agree. Other
        // funnel steps stay event counts.
        List<Map<String, Object>> bookingRequests = waitingBookingRequests(tenant, leads);
        Object funnelCounts = funnel.get("counts");
        if (funnelCounts instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Long> counts = (Map<String, Long>) funnelCounts;
            counts.put("BOOKING", Long.valueOf(bookingRequests.size()));
        }
        long leadCount = leads.size();
        long converted = funnelCount(funnel, "CONVERTED");
        double conversionPercent = leadCount == 0
                ? 0.0d
                : Math.round((converted * 100.0d / leadCount) * 100.0d) / 100.0d;
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("company", tenant.getCode());
        out.put("leadCount", Long.valueOf(leadCount));
        out.put("aiActions", Long.valueOf(chatCount));
        out.put("aiActionsToday", Long.valueOf(aiActionsToday));
        // Real revenue from customer payments (paid minus refunded, mock excluded).
        Map<String, Object> revenue = customerPaymentService == null ? null
                : customerPaymentService.revenueSummary(tenant);
        out.put("revenue", revenue == null ? Integer.valueOf(0) : revenue.get("monthRm"));
        out.put("revenueStored", Boolean.valueOf(revenue != null));
        out.put("revenueDetail", revenue);
        out.put("revenueByMonth", revenue == null ? null : revenue.get("revenueByMonth"));
        out.put("conversionPercent", Double.valueOf(conversionPercent));
        out.put("conversionNumerator", Long.valueOf(converted));
        out.put("conversionDenominator", Long.valueOf(leadCount));
        out.put("funnel", funnel);
        out.put("platforms", platforms(tenant, chatCount));
        out.put("serverNow", serverNow.toString());
        out.put("today", todayOps(tenant, leads));
        out.put("activity", activity(tenant, leads));
        out.put("bookingRequests", bookingRequests);
        out.put("bookingWaitingCount", Long.valueOf(bookingRequests.size()));
        long facebookLeadCount = leadRepository.countByTenantIdAndChannel(tenant.getId(), "facebook");
        out.put("facebookLeadCount", Long.valueOf(facebookLeadCount));
        long leadAdsLeadCount = leadRepository.countByTenantIdAndWaUserStartingWith(tenant.getId(), "fb-lead:");
        out.put("leadAdsLeadCount", Long.valueOf(leadAdsLeadCount));
        out.put("leadAdsAccess", leadAdsLeadCount > 0 ? "granted" : "gated");
        out.put("instagramLeadCount", Long.valueOf(
                leadRepository.countByTenantIdAndChannel(tenant.getId(), "instagram")));
        out.put("funnelPeople", funnelPeople(tenant, leads, bookingRequests));
        long dashboardMs = System.currentTimeMillis() - dashboardStarted;
        if (dashboardMs > 2000L) {
            log.warn("dashboard tenant={} slow ms={} leads={}", tenant.getCode(), dashboardMs, leads.size());
        } else {
            log.info("dashboard tenant={} ms={} leads={}", tenant.getCode(), dashboardMs, leads.size());
        }
        return out;
    }


    /**
     * Rows behind a dashboard number card. Tenant-scoped, contacts masked
     * (real phone/email only, else masked channel ID), IC never returned.
     * kind: leads|conversion|revenue|aiActions|bookings|handovers|posts|videos|stamps|aiReplies
     */
    @GetMapping("/dashboard/{tenantCode}/detail")
    public Map<String, Object> dashboardDetail(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String tenantCode,
            @RequestParam(value = "kind", required = false) String kind) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        String k = kind == null ? "" : kind.trim();
        ZoneId zone = ZoneId.of("Asia/Kuala_Lumpur");
        LocalDate day = LocalDate.now(zone);
        Instant start = day.atStartOfDay(zone).toInstant();
        Instant end = day.plusDays(1).atStartOfDay(zone).toInstant();
        List<Lead> leads = leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        Map<String, Lead> byWa = new HashMap<String, Lead>();
        for (Lead lead : leads) {
            if (lead.getWaUser() != null && !byWa.containsKey(lead.getWaUser())) {
                byWa.put(lead.getWaUser(), lead);
            }
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        long total = 0L;
        String note = null;
        if ("leads".equals(k)) {
            total = leads.size();
            for (Lead lead : leads) {
                if (rows.size() >= 200) break;
                rows.add(leadDetailRow(lead, lead.getLastMessageAt(),
                        lead.getInterestTreatment(), lead.getStatus() == null ? null : lead.getStatus().name()));
            }
        } else if ("conversion".equals(k)) {
            // Converted people from funnel events (same source as the % numerator), deduped.
            java.util.Set<String> seen = new HashSet<String>();
            for (FunnelEvent event : funnelEventRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
                if (event.getStep() == null || !"CONVERTED".equals(event.getStep().name())) continue;
                String key = event.getWaUser() == null ? "anon:" + event.getId() : event.getWaUser();
                if (!seen.add(key)) continue;
                Lead lead = event.getWaUser() == null ? null : byWa.get(event.getWaUser());
                if (lead != null) {
                    rows.add(leadDetailRow(lead, event.getCreatedAt(), event.getTreatment(), "CONVERTED"));
                } else {
                    Map<String, Object> row = personRow(null, event.getWaUser());
                    row.put("time", instantText(event.getCreatedAt()));
                    row.put("note", event.getTreatment());
                    row.put("status", "CONVERTED");
                    rows.add(row);
                }
            }
            // Leads flagged converted in CRM but without a funnel event still count as people.
            for (Lead lead : leads) {
                boolean conv = lead.isConverted() || lead.getStatus() == LeadStatus.CONVERTED;
                if (conv && lead.getWaUser() != null && seen.add(lead.getWaUser())) {
                    rows.add(leadDetailRow(lead, lead.getLastMessageAt(), lead.getInterestTreatment(), "CONVERTED"));
                }
            }
            total = rows.size();
            note = total + " converted / " + leads.size() + " leads";
        } else if ("revenue".equals(k)) {
            // Paid customer payments this month (net of refunds), newest first.
            Map<String, Object> summary = customerPaymentService == null ? null
                    : customerPaymentService.revenueSummary(tenant);
            if (customerPaymentService != null) {
                Object rowsObj = customerPaymentService.list(tenant).get("payments");
                if (rowsObj instanceof List) {
                    for (Object item : (List<?>) rowsObj) {
                        if (!(item instanceof Map) || rows.size() >= 200) continue;
                        @SuppressWarnings("unchecked")
                        Map<String, Object> pay = (Map<String, Object>) item;
                        String status = String.valueOf(pay.get("status"));
                        if (!("PAID".equals(status) || "PARTIALLY_REFUNDED".equals(status)
                                || "REFUNDED".equals(status))) continue;
                        if (Boolean.TRUE.equals(pay.get("mock"))) continue;
                        Map<String, Object> row = new LinkedHashMap<String, Object>();
                        row.put("id", pay.get("id"));
                        row.put("name", pay.get("customerName") == null ? pay.get("title") : pay.get("customerName"));
                        row.put("time", pay.get("paidAt"));
                        row.put("note", pay.get("title") + " · " + pay.get("kind") + " · net RM" + pay.get("netRm"));
                        row.put("status", status);
                        rows.add(row);
                    }
                }
            }
            total = rows.size();
            note = summary == null ? "Revenue is unavailable."
                    : "This month RM" + summary.get("monthRm") + " · today RM" + summary.get("todayRm")
                    + " · pending RM" + summary.get("pendingRm") + " (paid minus refunded; mock excluded).";
        } else if ("aiActions".equals(k) || "aiReplies".equals(k)) {
            List<ChatLog> chats = chatLogRepository
                    .findByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                            tenant.getId(), start, end);
            total = chats.size();
            for (int i = chats.size() - 1; i >= 0 && rows.size() < 200; i--) {
                ChatLog chat = chats.get(i);
                Lead lead = chat.getWaUser() == null ? null : byWa.get(chat.getWaUser());
                Map<String, Object> row = personRow(lead, chat.getWaUser());
                row.put("id", chat.getId());
                row.put("time", instantText(chat.getCreatedAt()));
                String q = chat.getQuestion() == null ? "" : chat.getQuestion().trim();
                if (q.length() > 120) q = q.substring(0, 120) + "…";
                row.put("note", q);
                row.put("status", chat.getIntent() != null ? chat.getIntent()
                        : chat.isDeterministic() ? "deterministic" : chat.getOutcome());
                rows.add(row);
            }
        } else if ("bookings".equals(k)) {
            List<BookingRequest> bookings = bookingRequestRepository
                    .findByTenantIdAndStatusAndSlotStartGreaterThanEqualAndSlotStartLessThan(
                            tenant.getId(), BookingRequest.CONFIRMED, start, end);
            total = bookings.size();
            for (BookingRequest b : bookings) {
                Lead lead = b.getWaUser() == null ? null : byWa.get(b.getWaUser());
                Map<String, Object> row = personRow(lead, b.getWaUser());
                if (b.getName() != null && !b.getName().trim().isEmpty()) row.put("name", b.getName().trim());
                row.put("id", b.getId());
                row.put("time", instantText(b.getSlotStart()));
                row.put("note", b.getTreatment());
                row.put("status", b.getStatus());
                rows.add(row);
            }
            if (rows.isEmpty()) {
                note = "No confirmed bookings scheduled today. Waiting requests are in CRM Booking requests.";
            }
        } else if ("handovers".equals(k)) {
            for (Lead lead : unresolvedHandovers(tenant.getId(), leads)) {
                total++;
                if (rows.size() < 200) {
                    rows.add(leadDetailRow(lead, lead.getHandoverAt() != null ? lead.getHandoverAt() : lead.getLastMessageAt(),
                            lead.getHandoverReason(), "HANDOVER"));
                }
            }
        } else if ("posts".equals(k)) {
            List<SocialPost> posts = socialPostRepository
                    .findByTenantIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThanOrderByScheduledAtAsc(
                            tenant.getId(), start, end);
            total = posts.size();
            for (SocialPost post : posts) {
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("id", post.getId());
                row.put("name", post.getPlatform() == null ? "Post" : post.getPlatform().name());
                String caption = post.getCaption() == null ? "" : post.getCaption().trim();
                if (caption.length() > 140) caption = caption.substring(0, 140) + "…";
                row.put("note", caption);
                row.put("time", instantText(post.getScheduledAt()));
                row.put("status", post.getStatus() == null ? null : post.getStatus().name());
                rows.add(row);
            }
        } else if ("videos".equals(k)) {
            List<VideoJob> jobs = videoJobRepository
                    .findByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(
                            tenant.getId(), start, end);
            total = jobs.size();
            for (VideoJob job : jobs) {
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("id", job.getId());
                row.put("name", job.getTitle() == null || job.getTitle().trim().isEmpty() ? "Video job" : job.getTitle().trim());
                row.put("note", job.getProvider());
                row.put("time", instantText(job.getCreatedAt()));
                row.put("status", job.getStatus() == null ? null : job.getStatus().name());
                rows.add(row);
            }
        } else if ("stamps".equals(k)) {
            List<LoyaltyStamp> stamps = loyaltyStampRepository
                    .findByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(
                            tenant.getId(), start, end);
            total = stamps.size();
            for (LoyaltyStamp stamp : stamps) {
                Lead lead = stamp.getWaUser() == null ? null : byWa.get(stamp.getWaUser());
                Map<String, Object> row = personRow(lead, stamp.getWaUser());
                row.put("id", stamp.getId());
                row.put("time", instantText(stamp.getCreatedAt()));
                row.put("note", (stamp.getKind() == null ? "Stamp" : stamp.getKind())
                        + " · balance " + stamp.getStampsAfter());
                row.put("status", stamp.getProgramId());
                rows.add(row);
            }
        } else {
            note = "Unknown dashboard detail.";
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("kind", k);
        out.put("total", Long.valueOf(total));
        out.put("rows", rows);
        out.put("note", note);
        out.put("zone", "Asia/Kuala_Lumpur");
        return out;
    }

    private static String instantText(Instant value) {
        return value == null ? null : value.toString();
    }

    /** Person row with masked contact only; never IC, never a raw PSID as contact. */
    private static Map<String, Object> personRow(Lead lead, String waUser) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        String name = lead != null && lead.getName() != null && !lead.getName().trim().isEmpty()
                ? lead.getName().trim() : LeadViews.channelIdMasked(lead, waUser);
        row.put("name", name == null || name.trim().isEmpty() ? "Anonymous" : name);
        row.put("waUser", waUser);
        row.put("channel", LeadViews.channelOf(lead));
        row.put("contact", LeadViews.displayContact(lead, waUser));
        row.put("channelIdMasked", LeadViews.channelIdMasked(lead, waUser));
        row.put("channelIdLabel", LeadViews.channelIdLabel(lead));
        return row;
    }

    private static Map<String, Object> leadDetailRow(Lead lead, Instant time, String note, String status) {
        Map<String, Object> row = personRow(lead, lead.getWaUser());
        row.put("id", lead.getId());
        row.put("time", instantText(time));
        row.put("note", note);
        row.put("status", status);
        return row;
    }

    private void ensureListedBookingsAsync(final Tenant tenant) {
        if (tenant == null || tenant.getId() == null) {
            return;
        }
        final java.util.concurrent.atomic.AtomicBoolean flag = ENSURING.computeIfAbsent(
                tenant.getId(), k -> new java.util.concurrent.atomic.AtomicBoolean(false));
        if (!flag.compareAndSet(false, true)) {
            return;
        }
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    conversationService.ensureListedBookings(tenant);
                } catch (RuntimeException ex) {
                    log.warn("ensureListedBookings failed tenant={}: {}", tenant.getCode(), ex.getMessage());
                } finally {
                    flag.set(false);
                }
            }
        }, "ensure-bookings-" + tenant.getId());
        t.setDaemon(true);
        t.start();
    }

    @GetMapping("/analytics/{tenantCode}")
    public Map<String, Object> analytics(@RequestHeader(value = "Authorization", required = false) String authorization,
                                         @PathVariable String tenantCode) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        Map<String, Object> out = dashboard(authorization, tenantCode);
        out.put("impressions", 0);
        out.put("clicks", 0);
        out.put("note", "Ad impressions and clicks stay 0 until an ad account is connected.");
        Map<String, Object> seo = googleSearchConsoleService.fetchSeoData(tenant);
        out.put("searchConsoleConnected", Boolean.TRUE.equals(seo.get("connected")));
        out.put("googleSearchConsole", seo);
        if (seo.get("keywords") != null) {
            out.put("keywords", seo.get("keywords"));
        }
        return out;
    }

    @GetMapping("/child/{tenantCode}")
    public Map<String, Object> child(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable String tenantCode) {
        return childView(portalAuthService.requireTenant(authorization, tenantCode));
    }

    @PostMapping("/child/{tenantCode}")
    public Map<String, Object> saveChild(@RequestHeader(value = "Authorization", required = false) String authorization,
                                         @PathVariable String tenantCode, @RequestBody Map<String, String> body) {
        Tenant tenant = portalAuthService.requireTenant(authorization, tenantCode);
        if (body.get("persona") != null) {
            tenant.setPersonaPrompt(body.get("persona"));
        }
        if (body.get("qualify") != null) {
            tenant.setSkillQualify(Boolean.parseBoolean(body.get("qualify")));
        }
        if (body.get("book") != null) {
            tenant.setSkillBook(Boolean.parseBoolean(body.get("book")));
        }
        if (body.get("followUp") != null) {
            tenant.setSkillFollowUp(Boolean.parseBoolean(body.get("followUp")));
        }
        if (body.get("handoff") != null) {
            tenant.setSkillHandoff(Boolean.parseBoolean(body.get("handoff")));
        }
        if (body.get("voiceCold") != null) {
            tenant.setVoiceCold(Boolean.parseBoolean(body.get("voiceCold")));
        }
        if (body.get("voicePostTreatment") != null) {
            tenant.setVoicePostTreatment(Boolean.parseBoolean(body.get("voicePostTreatment")));
        }
        if (body.get("voiceWinBack") != null) {
            tenant.setVoiceWinBack(Boolean.parseBoolean(body.get("voiceWinBack")));
        }
        if (body.containsKey("receptionistWhatsapp")) {
            String raw = body.get("receptionistWhatsapp");
            tenant.setReceptionistWhatsapp(raw == null || raw.trim().isEmpty() ? null : raw.trim());
        }
        return childView(tenantService.save(tenant));
    }

    private Map<String, Object> childView(Tenant tenant) {
        Map<String, Object> out = new HashMap<String, Object>();
        out.put("company", tenant.getCode());
        out.put("name", tenant.getName());
        out.put("persona", tenant.getPersonaPrompt());
        out.put("qualify", tenant.isSkillQualify());
        out.put("book", tenant.isSkillBook());
        out.put("followUp", tenant.isSkillFollowUp());
        out.put("handoff", tenant.isSkillHandoff());
        out.put("voiceCold", tenant.isVoiceCold());
        out.put("voicePostTreatment", tenant.isVoicePostTreatment());
        out.put("voiceWinBack", tenant.isVoiceWinBack());
        out.put("receptionistWhatsapp", tenant.getReceptionistWhatsapp());
        out.put("voiceKeyStored", Boolean.FALSE);
        out.put("voiceNote", "No voice provider key is stored. A call is not sent.");
        return out;
    }

    /**
     * Handovers still waiting on a human, one per customer — the same
     * filter as the Mobile handover list and the Chatbot sidebar badge,
     * so Dashboard / Mobile / Chatbot numbers always agree.
     */
    private List<Lead> unresolvedHandovers(Long tenantId, List<Lead> leads) {
        List<Lead> out = new ArrayList<Lead>();
        java.util.Set<String> seen = new HashSet<String>();
        for (Lead lead : leads) {
            if (!lead.isHandover()) continue;
            if (lead.getWaUser() == null || lead.getWaUser().trim().isEmpty()) continue;
            if (!seen.add(lead.getWaUser())) continue;
            List<ChatLog> turns = chatLogRepository.findByTenantIdAndWaUserOrderByIdDesc(
                    tenantId, lead.getWaUser(), PageRequest.of(0, 20));
            if (PushNotificationService.needsHuman(lead, turns)) {
                out.add(lead);
            }
        }
        return out;
    }

    private Map<String, Object> todayOps(Tenant tenant, List<Lead> leads) {
        ZoneId zone = ZoneId.of("Asia/Kuala_Lumpur");
        LocalDate day = LocalDate.now(zone);
        Instant start = day.atStartOfDay(zone).toInstant();
        Instant end = day.plusDays(1).atStartOfDay(zone).toInstant();
        // Same unresolved-handover filter as Mobile list + Chatbot badge.
        long handovers = unresolvedHandovers(tenant.getId(), leads).size();
        Map<String, Object> today = new LinkedHashMap<String, Object>();
        today.put("zone", "Asia/Kuala_Lumpur");
        today.put("bookings", Long.valueOf(bookingRequestRepository
                .countByTenantIdAndStatusAndSlotStartGreaterThanEqualAndSlotStartLessThan(
                        tenant.getId(), BookingRequest.CONFIRMED, start, end)));
        today.put("openHandovers", Long.valueOf(handovers));
        today.put("postsScheduled", Long.valueOf(socialPostRepository
                .countByTenantIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThan(tenant.getId(), start, end)));
        today.put("videoJobs", Long.valueOf(videoJobRepository
                .countByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(tenant.getId(), start, end)));
        today.put("stamps", Long.valueOf(loyaltyStampRepository
                .countByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(tenant.getId(), start, end)));
        today.put("aiActions", Long.valueOf(chatLogRepository
                .countByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(tenant.getId(), start, end)));
        return today;
    }

    @SuppressWarnings("unchecked")
    private static long funnelCount(Map<String, Object> funnel, String step) {
        Object countsObj = funnel.get("counts");
        if (!(countsObj instanceof Map)) {
            return 0L;
        }
        Object value = ((Map<String, Object>) countsObj).get(step);
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return 0L;
    }

    private List<Map<String, Object>> platforms(Tenant tenant, long whatsappMessages) {
        Map<SocialPlatform, Long> posts = new HashMap<SocialPlatform, Long>();
        for (Object[] row : socialPostRepository.countByPlatform(tenant.getId())) {
            if (row[0] instanceof SocialPlatform && row[1] instanceof Number) {
                posts.put((SocialPlatform) row[0], Long.valueOf(((Number) row[1]).longValue()));
            }
        }
        List<CompanyChannel> linked = companyChannelRepository.findByTenantId(tenant.getId());
        boolean whatsapp = accountValue(tenant.getMetaPhoneNumberId());
        String whatsappName = whatsapp ? tenant.getMetaPhoneNumberId().trim() : "";
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        Map<String, Object> whatsappRow = platform("whatsapp", "messages", whatsappMessages, whatsapp, true, whatsappName);
        // Real stamps only: webhook/template/connect stamp, else template sync.
        // Last customer message is activity, labelled as such by the UI.
        Instant whatsappSynced = latest(tenant.getWhatsappLastSyncAt(), tenant.getMetaTemplatesSyncedAt());
        whatsappRow.put("lastSyncedAt", whatsappSynced == null ? null : whatsappSynced.toString());
        whatsappRow.put("lastActivityAt", lastMessageAt(tenant.getId(), "whatsapp"));
        // No persisted WhatsApp sync-error field exists; never invent one.
        whatsappRow.put("syncState", whatsappSynced == null ? "never" : "ok");
        whatsappRow.put("retryable", Boolean.FALSE);
        rows.add(whatsappRow);
        rows.add(channelRow("facebook", "posts", posts.get(SocialPlatform.FACEBOOK), linked, lastMessageAt(tenant.getId(), "facebook")));
        rows.add(channelRow("instagram", "posts", posts.get(SocialPlatform.INSTAGRAM), linked, lastMessageAt(tenant.getId(), "instagram")));
        rows.add(channelRow("tiktok", "posts", posts.get(SocialPlatform.TIKTOK), linked));
        rows.add(channelRow("xhs", "posts", posts.get(SocialPlatform.XHS), linked));
        rows.add(channelRow("telegram", "posts", posts.get(SocialPlatform.TELEGRAM), linked));
        rows.add(channelRow("facebook-groups", "posts", null, linked));
        rows.add(channelRow("linkedin", "posts", posts.get(SocialPlatform.LINKEDIN), linked));
        rows.add(channelRow("x", "posts", null, linked));
        rows.add(channelRow("youtube-shorts", "posts", posts.get(SocialPlatform.YOUTUBE_SHORTS), linked));
        rows.add(channelRow("google-business", "posts", posts.get(SocialPlatform.GOOGLE_BUSINESS), linked));
        Long statusPosts = posts.get(SocialPlatform.WHATSAPP_STATUS);
        if (statusPosts != null && statusPosts.longValue() > 0L) {
            rows.add(platform("whatsapp-status", "posts", statusPosts, false, false, ""));
        }
        return rows;
    }

    private String lastMessageAt(Long tenantId, String channel) {
        try {
            Lead lead = leadRepository
                    .findFirstByTenantIdAndChannelOrderByLastMessageAtDesc(tenantId, channel)
                    .orElse(null);
            return lead == null || lead.getLastMessageAt() == null
                    ? null : lead.getLastMessageAt().toString();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static Instant latest(Instant a, Instant b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isAfter(b) ? a : b;
    }

    private static Map<String, Object> channelRow(String id, String metric, Long stored, List<CompanyChannel> linked) {
        return channelRow(id, metric, stored, linked, null);
    }

    private static Map<String, Object> channelRow(String id, String metric, Long stored, List<CompanyChannel> linked, String lastActivityAt) {
        CompanyChannel match = findChannel(linked, id);
        boolean connected = match != null && match.hasLogin();
        // Historical data survives disconnect: keep the account name and
        // last-synced time so counts are labelled, never zeroed or faked live.
        String name = accountName(linked, id);
        Map<String, Object> row = platform(id, metric, stored, connected, true, name);
        row.put("lastSyncedAt", match == null || match.getSyncedAt() == null
                ? null : match.getSyncedAt().toString());
        row.put("lastActivityAt", lastActivityAt);
        row.put("historical", Boolean.valueOf(!connected && stored != null && stored.longValue() > 0L));
        row.put("connectionNote", match == null ? null : match.getConnectionNote());
        row.put("syncState", syncState(match));
        // Retry button only where a real sync endpoint exists (FB/IG leads).
        row.put("retryable", Boolean.valueOf(connected
                && ("facebook".equals(id) || "instagram".equals(id))));
        return row;
    }

    /** Persisted last-sync outcome so a failure survives reload/restart. */
    public static String syncState(CompanyChannel match) {
        if (match == null) return "never";
        String state = match.getInsightsStatus() == null ? ""
                : match.getInsightsStatus().trim().toLowerCase();
        if ("error".equals(state)) return "failed";
        if ("partial".equals(state)) return "partial";
        if ("syncing".equals(state)) return "syncing";
        if ("ok".equals(state)) return "ok";
        return match.getSyncedAt() == null ? "never" : "ok";
    }

    private static CompanyChannel findChannel(List<CompanyChannel> linked, String platform) {
        for (CompanyChannel row : linked) {
            if (platform.equals(row.getPlatform())) {
                return row;
            }
        }
        return null;
    }

    private static String accountName(List<CompanyChannel> linked, String platform) {
        for (CompanyChannel row : linked) {
            if (platform.equals(row.getPlatform()) && accountValue(row.getAccountName())) {
                return row.getAccountName().trim();
            }
        }
        return "";
    }

    private static Map<String, Object> platform(String id, String metric, Long stored, boolean connected, boolean connectable, String accountName) {
        long value = stored == null ? 0L : stored.longValue();
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", id);
        row.put("metric", metric);
        row.put("value", Long.valueOf(value));
        row.put("connected", Boolean.valueOf(connected));
        row.put("connectable", Boolean.valueOf(connectable));
        row.put("accountName", accountName == null ? "" : accountName);
        return row;
    }

    /** A blank value or the local placeholder is not a stored account. */
    private static boolean accountValue(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return trimmed.length() > 0 && !"changeme".equalsIgnoreCase(trimmed);
    }

    /**
     * Waiting booking requests exactly as CRM lists them: BookingRequest rows
     * for this tenant, newest first, status COLLECTING or SENT_TO_RECEPTIONIST
     * (the CRM "Waiting for the team" set). Confirmed/rejected requests leave
     * this list, so team confirm/reject shows on the dashboard on refresh.
     */
    private List<Map<String, Object>> waitingBookingRequests(Tenant tenant, List<Lead> leads) {
        if (bookingExpiryService != null) {
            bookingExpiryService.expireStale(tenant.getId(), java.time.Instant.now());
        }
        Map<String, Lead> byWa = new HashMap<String, Lead>();
        for (Lead lead : leads) {
            if (lead.getWaUser() != null && !byWa.containsKey(lead.getWaUser())) {
                byWa.put(lead.getWaUser(), lead);
            }
        }
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (BookingRequest booking : bookingRequestRepository
                .findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (!BookingRequest.COLLECTING.equals(booking.getStatus())
                    && !BookingRequest.SENT_TO_RECEPTIONIST.equals(booking.getStatus())) {
                continue;
            }
            Map<String, Object> row = LeadViews.bookingDetail(booking, byWa.get(booking.getWaUser()));
            row.put("step", "BOOKING");
            row.put("time", booking.getCreatedAt() == null ? null : booking.getCreatedAt().toString());
            row.put("note", booking.getTreatment());
            rows.add(row);
        }
        return rows;
    }

    /** People behind each funnel count. At most 40 recent events per step. */
    private List<Map<String, Object>> funnelPeople(Tenant tenant, List<Lead> leads,
                                                   List<Map<String, Object>> bookingRequests) {
        Map<String, Lead> byWa = new HashMap<String, Lead>();
        for (Lead lead : leads) {
            if (lead.getWaUser() != null && !byWa.containsKey(lead.getWaUser())) {
                byWa.put(lead.getWaUser(), lead);
            }
        }
        Map<String, Integer> seen = new HashMap<String, Integer>();
        java.util.Set<String> seenPeople = new java.util.HashSet<String>();
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>(bookingRequests);
        for (FunnelEvent event : funnelEventRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId())) {
            if (event.getStep() == null || "BOOKING".equals(event.getStep().name())) {
                // BOOKING rows come from waitingBookingRequests (CRM source of
                // truth), never from funnel events.
                continue;
            }
            String step = event.getStep().name();
            // Latest row per person + step + note only. Repeat events for the
            // same customer (every synced message tracked INTEREST) collapse
            // into one pop-out row; a different treatment stays separate.
            if (event.getWaUser() != null && !event.getWaUser().trim().isEmpty()) {
                String noteKey = event.getTreatment() != null && !event.getTreatment().trim().isEmpty()
                        ? event.getTreatment().trim().toLowerCase(java.util.Locale.ROOT)
                        : event.getUtmCampaign() != null ? event.getUtmCampaign().trim().toLowerCase(java.util.Locale.ROOT) : "";
                if (!seenPeople.add(step + "|" + event.getWaUser() + "|" + noteKey)) {
                    continue;
                }
            }
            int count = seen.containsKey(step) ? seen.get(step).intValue() : 0;
            if (count >= 40) {
                continue;
            }
            seen.put(step, Integer.valueOf(count + 1));
            Lead lead = event.getWaUser() == null ? null : byWa.get(event.getWaUser());
            BookingRequest booking = null;
            if ("BOOKING".equals(step) && event.getWaUser() != null) {
                booking = conversationService.latestBooking(tenant, event.getWaUser());
            }
            rows.add(funnelPerson(event, lead, booking));
        }
        return rows;
    }

    private static Map<String, Object> funnelPerson(FunnelEvent event, Lead lead, BookingRequest booking) {
        Map<String, Object> row = booking == null
                ? new LinkedHashMap<String, Object>()
                : LeadViews.bookingDetail(booking, lead);
        row.put("step", event.getStep().name());
        row.put("time", event.getCreatedAt() == null ? null : event.getCreatedAt().toString());
        if (booking == null) {
            String name = lead != null && lead.getName() != null && !lead.getName().trim().isEmpty()
                    ? lead.getName().trim()
                    : LeadViews.channelIdMasked(lead, event.getWaUser());
            if (name == null || name.trim().isEmpty()) {
                name = event.getUtmSource();
            }
            // Real phone/email only; a Messenger PSID is a masked channel ID,
            // never shown raw as CONTACT.
            row.put("name", name);
            row.put("waUser", event.getWaUser());
            row.put("channel", LeadViews.channelOf(lead));
            row.put("contact", LeadViews.displayContact(lead, event.getWaUser()));
            row.put("channelIdMasked", LeadViews.channelIdMasked(lead, event.getWaUser()));
            row.put("channelIdLabel", LeadViews.channelIdLabel(lead));
            row.put("ic", lead == null ? null : SensitiveIds.maskIc(lead.getIc()));
            row.put("mainConcern", lead == null ? null : lead.getMainConcern());
            row.put("occupation", lead == null ? null : lead.getOccupation());
            row.put("budget", lead == null ? null : lead.getBudget());
            row.put("referralSource", lead == null ? null : lead.getReferralSource());
            row.put("visitType", lead == null ? null : lead.getVisitType());
            row.put("previousTreatments", lead == null ? null : lead.getPreviousTreatments());
            row.put("preferredDate", lead == null ? null : lead.getPreferredDay());
        }
        String note = event.getTreatment();
        if (note == null || note.trim().isEmpty()) {
            note = event.getUtmCampaign();
        }
        if (note == null || note.trim().isEmpty()) {
            note = event.getUtmSource();
        }
        row.put("note", note);
        return row;
    }

    /**
     * Conversation list + latest page per contact only.
     * Earlier turns stay on the server until staff scroll up in the thread.
     */
    private List<Map<String, Object>> activity(Tenant tenant, List<Lead> leads) {
        Map<String, Lead> byWa = new HashMap<String, Lead>();
        for (Lead lead : leads) {
            if (lead.getWaUser() != null && !byWa.containsKey(lead.getWaUser())) {
                // Clear polluted contact/occupation so Conversation chips and sidebar stay correct.
                Lead sanitized = conversationService.sanitizeAndSaveLead(lead);
                byWa.put(lead.getWaUser(), sanitized);
                String bsuid = lead.getWaBsuid() == null ? "" : lead.getWaBsuid().trim();
                if (!bsuid.isEmpty() && !byWa.containsKey(bsuid)) {
                    byWa.put(bsuid, sanitized);
                }
            }
        }
        List<ChatLog> recent = new ArrayList<ChatLog>();
        java.util.Set<String> fetchedWa = new java.util.HashSet<String>();
        for (Lead lead : leads) {
            if (lead.getWaUser() == null || lead.getWaUser().trim().isEmpty()
                    || !fetchedWa.add(lead.getWaUser())) {
                continue;
            }
            List<ChatLog> page = chatLogRepository.findByTenantIdAndWaUserOrderByIdDesc(
                    tenant.getId(),
                    lead.getWaUser(),
                    PageRequest.of(0, ConversationService.INBOX_PAGE));
            recent.addAll(page);
            // BSUID alias rows belong to the same WhatsApp session.
            String bsuid = lead.getWaBsuid() == null ? "" : lead.getWaBsuid().trim();
            if (!bsuid.isEmpty() && !bsuid.equals(lead.getWaUser())
                    && fetchedWa.add(bsuid)) {
                recent.addAll(chatLogRepository.findByTenantIdAndWaUserOrderByIdDesc(
                        tenant.getId(), bsuid,
                        PageRequest.of(0, ConversationService.INBOX_PAGE)));
            }
        }
        // Orphan rows (wa_user null/blank, pre-identity-capture) still belong
        // to a conversation the team must see; surface them as one session.
        recent.addAll(chatLogRepository.findOrphansByTenantId(
                tenant.getId(), PageRequest.of(0, ConversationService.INBOX_PAGE)));
        // Bot owns the chat again but an empty/[held] turn was left after handover — answer it now.
        resumeStuckBotTurns(tenant, recent, byWa);
        Collections.sort(recent, new Comparator<ChatLog>() {
            public int compare(ChatLog left, ChatLog right) {
                Instant a = left.getCreatedAt();
                Instant b = right.getCreatedAt();
                if (a == null && b == null) {
                    return 0;
                }
                if (a == null) {
                    return 1;
                }
                if (b == null) {
                    return -1;
                }
                return b.compareTo(a);
            }
        });
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        Map<String, BookingRequest> latestBooking = new HashMap<String, BookingRequest>();
        for (ChatLog chat : recent) {
            Lead activityLead = byWa.get(chat.getWaUser());
            Map<String, Object> row = LeadViews.chatActivity(chat, activityLead);
            if (activityLead != null && activityLead.getWaUser() != null
                    && !activityLead.getWaUser().equals(chat.getWaUser())) {
                // BSUID-key rows display in the lead's one session.
                row.put("waUser", activityLead.getWaUser());
            }
            if (chat.getWaUser() == null || chat.getWaUser().trim().isEmpty()) {
                row.put("waUser", "orphan:unknown");
                if (row.get("name") == null) {
                    row.put("name", "Unknown customer");
                }
                row.put("channel", "whatsapp");
            }
            String waUser = chat.getWaUser();
            if (waUser != null && !latestBooking.containsKey(waUser)) {
                latestBooking.put(waUser, conversationService.latestBooking(tenant, waUser));
            }
            BookingRequest booking = waUser == null ? null : latestBooking.get(waUser);
            String slotLabel = conversationService.bookedSlotLabel(booking);
            if (slotLabel != null) {
                row.put("bookingStatus", BookingRequest.CONFIRMED);
                row.put("bookedSlot", slotLabel);
            }
            rows.add(row);
        }
        return rows;
    }

    private void resumeStuckBotTurns(Tenant tenant, List<ChatLog> chats, Map<String, Lead> byWa) {
        Instant stuckBefore = Instant.now().minusSeconds(45);
        Set<String> pending = new HashSet<String>();
        for (int i = 0; i < chats.size(); i++) {
            ChatLog chat = chats.get(i);
            if (chat == null || chat.getWaUser() == null) {
                continue;
            }
            String answer = chat.getAnswer() == null ? "" : chat.getAnswer().trim();
            // [held] = parked for staff. Empty = only resume if older than 45s (stuck after handback).
            if (CustomerMessageService.HELD_ANSWER.equals(answer)) {
                pending.add(chat.getWaUser());
            } else if (answer.isEmpty() && chat.getCreatedAt() != null && chat.getCreatedAt().isBefore(stuckBefore)) {
                pending.add(chat.getWaUser());
            }
        }
        for (String waUser : pending) {
            Lead lead = byWa.get(waUser);
            if (lead == null || lead.isHandover()) {
                continue;
            }
            try {
                whatsAppInboundService.answerHeldAfterHandback(tenant, waUser);
            } catch (RuntimeException ex) {
                log.warn("Stuck-turn resume failed for {}: {}", waUser, ex.getMessage());
            }
        }
    }
}
