package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.CustomerPayment;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PushNotificationLog;
import com.clinicbot.domain.PushPreference;
import com.clinicbot.domain.PushSubscription;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.CustomerPaymentRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PushNotificationLogRepository;
import com.clinicbot.repository.PushPreferenceRepository;
import com.clinicbot.repository.PushSubscriptionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * PWA push notifications + mobile home data.
 *
 * Events are found by a short poller over the last 15 minutes (handover,
 * new lead, booking request, paid payment) instead of hooks in every channel, so
 * WhatsApp / Facebook / Instagram / website all notify the same way.
 * Each event is claimed in push_notification_log before sending, so it is
 * pushed at most once. Per-user switches live in push_preference; a user
 * with no row gets every type once they enable push on a device.
 * Bookings are team-confirm requests — push text never promises a slot.
 */
@Service
public class PushNotificationService {

    private static final Logger log = LoggerFactory.getLogger(PushNotificationService.class);
    static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");
    private static final long WINDOW_SECONDS = 15L * 60L;
    private static final int SUMMARY_THRESHOLD = 5;
    private static final String SAMPLE_WA = "60110001111";

    public static final String TYPE_HANDOVER = "handover";
    public static final String TYPE_NEW_LEAD = "new_lead";
    public static final String TYPE_BOOKING = "booking";
    public static final String TYPE_PAYMENT = "payment";
    public static final String TYPE_TEST = "test";

    private final WebPushService webPush;
    private final PushSubscriptionRepository subscriptionRepo;
    private final PushPreferenceRepository preferenceRepo;
    private final PushNotificationLogRepository logRepo;
    private final LeadRepository leadRepo;
    private final BookingRequestRepository bookingRepo;
    private final ChatLogRepository chatLogRepo;
    private BookingExpiryService bookingExpiryService;
    private CustomerPaymentRepository paymentRepo;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPaymentRepo(CustomerPaymentRepository paymentRepo) {
        this.paymentRepo = paymentRepo;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBookingExpiryService(BookingExpiryService bookingExpiryService) {
        this.bookingExpiryService = bookingExpiryService;
    }

    private void expireStale(Long tenantId) {
        if (bookingExpiryService != null) {
            bookingExpiryService.expireStale(tenantId, Instant.now());
        }
    }

    public PushNotificationService(WebPushService webPush,
                                   PushSubscriptionRepository subscriptionRepo,
                                   PushPreferenceRepository preferenceRepo,
                                   PushNotificationLogRepository logRepo,
                                   LeadRepository leadRepo,
                                   BookingRequestRepository bookingRepo,
                                   ChatLogRepository chatLogRepo) {
        this.webPush = webPush;
        this.subscriptionRepo = subscriptionRepo;
        this.preferenceRepo = preferenceRepo;
        this.logRepo = logRepo;
        this.leadRepo = leadRepo;
        this.bookingRepo = bookingRepo;
        this.chatLogRepo = chatLogRepo;
    }

    // ---- preferences / subscriptions ----

    @Transactional(readOnly = true)
    public PushPreference preferenceFor(Long tenantId, Long userId) {
        PushPreference pref = preferenceRepo.findByUserId(userId).orElse(null);
        if (pref == null) {
            pref = new PushPreference();
            pref.setTenantId(tenantId);
            pref.setUserId(userId);
        }
        return pref;
    }

    @Transactional
    public PushPreference savePreference(Long tenantId, Long userId, Boolean handover,
                                         Boolean newLead, Boolean booking, String lang) {
        return savePreference(tenantId, userId, handover, newLead, booking, null, lang);
    }

    @Transactional
    public PushPreference savePreference(Long tenantId, Long userId, Boolean handover,
                                         Boolean newLead, Boolean booking, Boolean payment,
                                         String lang) {
        PushPreference pref = preferenceRepo.findByUserId(userId).orElse(null);
        if (pref == null) {
            pref = new PushPreference();
            pref.setUserId(userId);
        }
        pref.setTenantId(tenantId);
        if (handover != null) pref.setHandoverEnabled(handover.booleanValue());
        if (newLead != null) pref.setNewLeadEnabled(newLead.booleanValue());
        if (booking != null) pref.setBookingEnabled(booking.booleanValue());
        if (payment != null) pref.setPaymentEnabled(payment);
        if (lang != null && ("en".equals(lang) || "ms".equals(lang) || "zh".equals(lang))) {
            pref.setLang(lang);
        }
        pref.setUpdatedAt(Instant.now());
        return preferenceRepo.save(pref);
    }

    @Transactional
    public PushSubscription subscribe(Long tenantId, Long userId, String endpoint,
                                      String p256dh, String auth, String userAgent) {
        if (endpoint == null || !endpoint.startsWith("https://") || endpoint.length() > 1024) {
            throw new IllegalArgumentException("Invalid push endpoint.");
        }
        // Validate keys decode to the right shapes before storing them.
        if (WebPushService.base64UrlDecode(p256dh).length != 65
                || WebPushService.base64UrlDecode(auth).length < 12) {
            throw new IllegalArgumentException("Invalid push keys.");
        }
        PushSubscription sub = subscriptionRepo.findByEndpoint(endpoint).orElse(null);
        if (sub == null) {
            sub = new PushSubscription();
            sub.setEndpoint(endpoint);
        }
        sub.setTenantId(tenantId);
        sub.setUserId(userId);
        sub.setP256dh(p256dh);
        sub.setAuth(auth);
        sub.setUserAgent(userAgent == null ? null
                : userAgent.substring(0, Math.min(512, userAgent.length())));
        sub.setLastSeenAt(Instant.now());
        return subscriptionRepo.save(sub);
    }

    @Transactional
    public void unsubscribe(Long userId, String endpoint) {
        if (endpoint == null) return;
        PushSubscription sub = subscriptionRepo.findByEndpoint(endpoint).orElse(null);
        if (sub != null && userId != null && userId.equals(sub.getUserId())) {
            subscriptionRepo.delete(sub);
        }
    }

    public long deviceCount(Long userId) {
        return subscriptionRepo.countByUserId(userId);
    }

    static boolean typeEnabled(PushPreference pref, String type) {
        if (pref == null) return true;
        if (TYPE_HANDOVER.equals(type)) return pref.isHandoverEnabled();
        if (TYPE_NEW_LEAD.equals(type)) return pref.isNewLeadEnabled();
        if (TYPE_BOOKING.equals(type)) return pref.isBookingEnabled();
        if (TYPE_PAYMENT.equals(type)) return pref.isPaymentEnabled();
        return true; // test pushes always go to the user who asked
    }

    // ---- badges + mobile home ----

    @Transactional
    public Map<String, Object> badges(Long tenantId) {
        expireStale(tenantId);
        // Same unresolved-handover filter as the Mobile list, so the badge
        // count always matches the rows staff actually see.
        long handover = unresolvedHandoverLeads(tenantId).size();
        long pendingBookings = bookingRepo.countByTenantIdAndStatus(
                tenantId, BookingRequest.SENT_TO_RECEPTIONIST);
        LocalDate today = LocalDate.now(ZONE);
        Instant from = today.atStartOfDay(ZONE).toInstant();
        Instant to = today.plusDays(1).atStartOfDay(ZONE).toInstant();
        long bookingsToday = bookingRepo
                .findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                        tenantId,
                        Arrays.asList(BookingRequest.CONFIRMED, BookingRequest.SENT_TO_RECEPTIONIST),
                        from, to)
                .size();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("handover", handover);
        out.put("pendingBookings", pendingBookings);
        out.put("bookingsToday", bookingsToday);
        out.put("total", handover + pendingBookings);
        return out;
    }

    /**
     * Mobile handover inbox: ONLY conversations still waiting on a human.
     * Bot-answered chats, chats staff already replied to, and booking
     * requests (they live in the Bookings tab) never appear here.
     * One row per customer (waUser), newest first.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> inbox(Tenant tenant, int limit) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Lead lead : unresolvedHandoverLeads(tenant.getId())) {
            if (out.size() >= limit) break;
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("waUser", lead.getWaUser());
            row.put("name", displayName(lead));
            row.put("channel", lead.getChannel() == null || lead.getChannel().isEmpty()
                    ? "whatsapp" : lead.getChannel());
            row.put("handover", Boolean.TRUE);
            row.put("handoverReason", lead.getHandoverReason());
            row.put("status", lead.getStatus() == null ? null : lead.getStatus().name());
            row.put("lastMessageAt", lead.getLastMessageAt());
            row.put("snippet", customerSnippet(recentTurns(tenant.getId(), lead.getWaUser())));
            out.add(row);
        }
        return out;
    }

    /** Deduped leads whose handover is still unresolved (see needsHuman). */
    private List<Lead> unresolvedHandoverLeads(Long tenantId) {
        List<Lead> out = new ArrayList<Lead>();
        Set<String> seen = new HashSet<String>();
        for (Lead lead : leadRepo.findByTenantIdOrderByLastMessageAtDesc(tenantId)) {
            if (!lead.isHandover()) continue;
            if (lead.getWaUser() == null || lead.getWaUser().trim().isEmpty()) continue;
            if (!seen.add(lead.getWaUser())) continue;
            if (needsHuman(lead, recentTurns(tenantId, lead.getWaUser()))) {
                out.add(lead);
            }
        }
        return out;
    }

    private List<ChatLog> recentTurns(Long tenantId, String waUser) {
        return chatLogRepo.findByTenantIdAndWaUserOrderByIdDesc(
                tenantId, waUser, PageRequest.of(0, 20));
    }

    /**
     * True when a human still owes this customer a reply. Scans turns
     * newest-first for the decisive one, skipping promo/reminder/imported
     * outbound copies:
     * - staff spoke last -> resolved, false (even if the flag is still on)
     * - customer turn held/empty, or bot only sent the handover notice
     *   (outcome=handover) -> true
     * - bot gave a normal answer after the handover started -> false
     *   (stale flag; booking-reason handovers are the Bookings tab's job)
     * - bot answered before a manual/website takeover -> true
     * - no turns at all (website handover) -> true
     */
    public static boolean needsHuman(Lead lead, List<ChatLog> turnsDesc) {
        if (lead == null || !lead.isHandover()) return false;
        if (turnsDesc != null) {
            for (ChatLog turn : turnsDesc) {
                String question = turn.getQuestion() == null ? "" : turn.getQuestion().trim();
                String answer = turn.getAnswer() == null ? "" : turn.getAnswer().trim();
                if (isStaffTurn(turn, question, answer)) return false;
                if (question.isEmpty() || "[promo]".equals(question)
                        || "[reminder]".equals(question)
                        || MetaSystemEvent.isSystemRow(question, answer, turn.getOutcome())) {
                    continue; // outbound-only copy / system notice, not a customer turn
                }
                if (answer.isEmpty() || CustomerMessageService.HELD_ANSWER.equals(answer)) {
                    return true;
                }
                if ("handover".equals(turn.getOutcome())) return true;
                // Bot answered normally. Booking handovers belong to the
                // Bookings waiting list, not this inbox.
                if ("booking".equals(lead.getHandoverReason())) return false;
                Instant handoverAt = lead.getHandoverAt();
                Instant turnAt = turn.getCreatedAt();
                return handoverAt == null || turnAt == null || turnAt.isBefore(handoverAt);
            }
        }
        return !"booking".equals(lead.getHandoverReason());
    }

    private static boolean isStaffTurn(ChatLog turn, String question, String answer) {
        return "[staff]".equals(question) || answer.startsWith("[staff]")
                || "staff".equals(turn.getEmotion());
    }

    /** Latest customer line (never the bot's reply) for the row snippet. */
    static String customerSnippet(List<ChatLog> turnsDesc) {
        if (turnsDesc != null) {
            for (ChatLog turn : turnsDesc) {
                String question = turn.getQuestion() == null ? "" : turn.getQuestion().trim();
                if (question.isEmpty() || "[staff]".equals(question)
                        || "[promo]".equals(question) || "[reminder]".equals(question)
                        || MetaSystemEvent.isSystemRow(question, turn.getAnswer(), turn.getOutcome())) {
                    continue;
                }
                return clip(question, 140);
            }
        }
        return "";
    }

    /** Today's bookings (KL day) plus pending team-confirm requests. */
    @Transactional
    public Map<String, Object> bookingsToday(Tenant tenant) {
        expireStale(tenant.getId());
        LocalDate today = LocalDate.now(ZONE);
        Instant from = today.atStartOfDay(ZONE).toInstant();
        Instant to = today.plusDays(1).atStartOfDay(ZONE).toInstant();
        List<Map<String, Object>> todayRows = new ArrayList<Map<String, Object>>();
        for (BookingRequest b : bookingRepo
                .findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                        tenant.getId(),
                        Arrays.asList(BookingRequest.CONFIRMED, BookingRequest.SENT_TO_RECEPTIONIST),
                        from, to)) {
            todayRows.add(bookingRow(b));
        }
        List<Map<String, Object>> pendingRows = new ArrayList<Map<String, Object>>();
        for (BookingRequest b : bookingRepo.findByTenantIdAndStatusInOrderByCreatedAtAsc(
                tenant.getId(), Arrays.asList(BookingRequest.SENT_TO_RECEPTIONIST))) {
            pendingRows.add(bookingRow(b));
            if (pendingRows.size() >= 30) break;
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("date", today.toString());
        out.put("today", todayRows);
        out.put("pending", pendingRows);
        return out;
    }

    private Map<String, Object> bookingRow(BookingRequest b) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("id", b.getId());
        row.put("name", b.getName());
        row.put("phone", b.getPhone());
        row.put("waUser", b.getWaUser());
        row.put("treatment", b.getTreatment());
        row.put("status", b.getStatus());
        row.put("slotStart", b.getSlotStart());
        row.put("slotEnd", b.getSlotEnd());
        row.put("preferredDate", b.getPreferredDate());
        row.put("preferredTime", b.getPreferredTime());
        row.put("createdAt", b.getCreatedAt());
        return row;
    }

    // ---- sending ----

    /**
     * Push one event to every enabled device of the tenant's users.
     * Returns how many devices accepted it. No-op (0) when VAPID is unset.
     */
    public int notifyTenant(Long tenantId, String type, String detail, String url, String tag) {
        if (!webPush.configured()) return 0;
        List<PushSubscription> subs = subscriptionRepo.findByTenantId(tenantId);
        if (subs.isEmpty()) return 0;
        Map<Long, PushPreference> prefs = new LinkedHashMap<Long, PushPreference>();
        for (PushPreference pref : preferenceRepo.findByTenantId(tenantId)) {
            prefs.put(pref.getUserId(), pref);
        }
        long badge = 0;
        try {
            badge = ((Number) badges(tenantId).get("total")).longValue();
        } catch (RuntimeException ignored) {
            // badge is decoration; never block the push on it
        }
        int sent = 0;
        for (PushSubscription sub : subs) {
            PushPreference pref = prefs.get(sub.getUserId());
            if (!typeEnabled(pref, type)) continue;
            String lang = pref == null || pref.getLang() == null ? "en" : pref.getLang();
            String[] text = pushText(type, lang, detail);
            String payload = payloadJson(text[0], text[1], url, tag, badge);
            int status = webPush.send(sub.getEndpoint(), sub.getP256dh(), sub.getAuth(), payload, tag);
            if (status == 201 || status == 200 || status == 202) {
                sent++;
            } else if (status == 404 || status == 410) {
                try {
                    subscriptionRepo.delete(sub);
                } catch (RuntimeException ignored) {
                    // already gone
                }
            }
        }
        return sent;
    }

    /** Test push to only this user's devices. */
    public int notifyUser(Long tenantId, Long userId) {
        if (!webPush.configured()) return 0;
        PushPreference pref = preferenceFor(tenantId, userId);
        String lang = pref.getLang() == null ? "en" : pref.getLang();
        String[] text = pushText(TYPE_TEST, lang, "");
        String payload = payloadJson(text[0], text[1], "/app?page=mobile", "antcore-test", 0);
        int sent = 0;
        for (PushSubscription sub : subscriptionRepo.findByUserId(userId)) {
            int status = webPush.send(sub.getEndpoint(), sub.getP256dh(), sub.getAuth(),
                    payload, "antcore-test");
            if (status == 201 || status == 200 || status == 202) sent++;
            else if (status == 404 || status == 410) subscriptionRepo.delete(sub);
        }
        return sent;
    }

    static String payloadJson(String title, String body, String url, String tag, long badge) {
        return "{\"title\":\"" + jsonEscape(title)
                + "\",\"body\":\"" + jsonEscape(body)
                + "\",\"url\":\"" + jsonEscape(url == null ? "/app?page=mobile" : url)
                + "\",\"tag\":\"" + jsonEscape(tag == null ? "antcore" : tag)
                + "\",\"badge\":" + badge + "}";
    }

    static String jsonEscape(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", " ").replace("\r", " ");
    }

    /** Localized push title/body. Detail is a name / treatment string. */
    static String[] pushText(String type, String lang, String detail) {
        String who = detail == null || detail.trim().isEmpty() ? "" : detail.trim();
        if ("ms".equals(lang)) {
            if (TYPE_HANDOVER.equals(type)) return new String[]{
                    "Perlu perhatian manusia",
                    (who.isEmpty() ? "Seorang pelanggan" : who) + " menunggu balasan pasukan anda."};
            if (TYPE_NEW_LEAD.equals(type)) return new String[]{
                    "Lead baharu", (who.isEmpty() ? "Lead baharu masuk." : who + " baru masuk.")};
            if (TYPE_PAYMENT.equals(type)) return new String[]{
                    "Pembayaran diterima",
                    (who.isEmpty() ? "Pembayaran pelanggan telah diterima." : who)};
            if (TYPE_BOOKING.equals(type)) return new String[]{
                    "Permintaan tempahan baharu",
                    (who.isEmpty() ? "Tempahan menunggu pengesahan pasukan." : who + " — menunggu pengesahan pasukan.")};
            return new String[]{"AntcoreAI", "Notifikasi ujian — push berfungsi pada peranti ini."};
        }
        if ("zh".equals(lang)) {
            if (TYPE_HANDOVER.equals(type)) return new String[]{
                    "需要人工跟进", (who.isEmpty() ? "一位客户" : who) + " 正在等待团队回复。"};
            if (TYPE_NEW_LEAD.equals(type)) return new String[]{
                    "新 Lead", who.isEmpty() ? "有新 lead 进来。" : who + " 刚进来。"};
            if (TYPE_PAYMENT.equals(type)) return new String[]{
                    "已收到付款", who.isEmpty() ? "客户付款已收到。" : who};
            if (TYPE_BOOKING.equals(type)) return new String[]{
                    "新的预约请求",
                    who.isEmpty() ? "预约等待团队确认。" : who + " — 等待团队确认。"};
            return new String[]{"AntcoreAI", "测试通知 — 此设备推送正常。"};
        }
        if (TYPE_HANDOVER.equals(type)) return new String[]{
                "Human handover needed",
                (who.isEmpty() ? "A customer" : who) + " is waiting for your team to reply."};
        if (TYPE_NEW_LEAD.equals(type)) return new String[]{
                "New lead", who.isEmpty() ? "A new lead just came in." : who + " just came in."};
        if (TYPE_PAYMENT.equals(type)) return new String[]{
                "Payment received",
                who.isEmpty() ? "A customer payment was received." : who};
        if (TYPE_BOOKING.equals(type)) return new String[]{
                "New booking request",
                who.isEmpty() ? "A booking is waiting for team confirmation."
                        : who + " — waiting for team confirmation."};
        return new String[]{"AntcoreAI", "Test notification — push works on this device."};
    }

    // ---- event poller ----

    @Scheduled(fixedDelay = 45000L, initialDelay = 60000L)
    public void pollEvents() {
        if (!webPush.configured()) return;
        try {
            scan(Instant.now().minusSeconds(WINDOW_SECONDS));
        } catch (RuntimeException ex) {
            log.warn("Push event scan failed: {}", ex.getMessage());
        }
    }

    /** Claim + send fresh events. Grouped per tenant/type; bursts summarise. */
    void scan(Instant from) {
        Map<String, List<Event>> grouped = new LinkedHashMap<String, List<Event>>();

        for (Lead lead : leadRepo.findByHandoverTrueAndHandoverAtGreaterThanEqualOrderByHandoverAtAsc(from)) {
            if (skipLead(lead)) continue;
            long at = lead.getHandoverAt() == null ? 0 : lead.getHandoverAt().getEpochSecond();
            add(grouped, new Event(lead.getTenantId(), TYPE_HANDOVER,
                    "handover:" + lead.getId() + ":" + at,
                    displayName(lead), "/app?page=mobile&tab=inbox"));
        }
        for (Lead lead : leadRepo.findByCreatedAtGreaterThanEqualOrderByCreatedAtAsc(from)) {
            if (skipLead(lead) || lead.isHandover()) continue; // handover push covers it
            add(grouped, new Event(lead.getTenantId(), TYPE_NEW_LEAD,
                    "lead:" + lead.getId(),
                    displayName(lead) + channelSuffix(lead), "/app?page=mobile&tab=inbox"));
        }
        for (BookingRequest booking : bookingRepo
                .findByStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(
                        BookingRequest.SENT_TO_RECEPTIONIST, from)) {
            add(grouped, new Event(booking.getTenantId(), TYPE_BOOKING,
                    "booking:" + booking.getId(),
                    bookingDetail(booking), "/app?page=mobile&tab=bookings"));
        }

        if (paymentRepo != null) {
            for (CustomerPayment payment : paymentRepo
                    .findByStatusAndPaidAtGreaterThanEqualOrderByPaidAtAsc(
                            CustomerPayment.PAID, from)) {
                if (payment.isMock() || payment.getTenantId() == null) continue;
                add(grouped, new Event(payment.getTenantId(), TYPE_PAYMENT,
                        "payment:" + payment.getId(),
                        paymentDetail(payment), "/app?page=payments"));
            }
        }

        for (List<Event> events : grouped.values()) {
            List<Event> fresh = new ArrayList<Event>();
            for (Event event : events) {
                if (claim(event)) fresh.add(event);
            }
            if (fresh.isEmpty()) continue;
            Event first = fresh.get(0);
            if (fresh.size() > SUMMARY_THRESHOLD) {
                notifyTenant(first.tenantId, first.type,
                        fresh.size() + " new — open AntcoreAI to review",
                        first.url, "antcore-" + first.type);
            } else {
                for (Event event : fresh) {
                    notifyTenant(event.tenantId, event.type, event.detail,
                            event.url, "antcore-" + event.type + "-" + event.dedupeKey);
                }
            }
        }
    }

    private void add(Map<String, List<Event>> grouped, Event event) {
        String key = event.tenantId + ":" + event.type;
        List<Event> list = grouped.get(key);
        if (list == null) {
            list = new ArrayList<Event>();
            grouped.put(key, list);
        }
        list.add(event);
    }

    /** Insert-first dedupe. True only for the first claim of an event. */
    boolean claim(Event event) {
        if (logRepo.existsByDedupeKey(event.dedupeKey)) return false;
        PushNotificationLog row = new PushNotificationLog();
        row.setTenantId(event.tenantId);
        row.setType(event.type);
        row.setDedupeKey(event.dedupeKey);
        try {
            logRepo.save(row);
            return true;
        } catch (RuntimeException ex) {
            return false; // unique-key race: another scan claimed it
        }
    }

    static boolean skipLead(Lead lead) {
        if (lead == null || lead.getTenantId() == null) return true;
        if (SAMPLE_WA.equals(lead.getWaUser())) return true;
        return "onboarding-import".equals(lead.getReferralSource());
    }

    static String displayName(Lead lead) {
        if (lead.getName() != null && !lead.getName().trim().isEmpty()) return lead.getName().trim();
        if (lead.getPhone() != null && !lead.getPhone().trim().isEmpty()) return lead.getPhone().trim();
        return lead.getWaUser() == null ? "" : lead.getWaUser();
    }

    private static String channelSuffix(Lead lead) {
        String channel = lead.getChannel();
        if (channel == null || channel.isEmpty() || "whatsapp".equals(channel)) return "";
        return " (" + channel + ")";
    }

    static String bookingDetail(BookingRequest booking) {
        StringBuilder detail = new StringBuilder();
        if (booking.getName() != null && !booking.getName().trim().isEmpty()) {
            detail.append(booking.getName().trim());
        }
        if (booking.getTreatment() != null && !booking.getTreatment().trim().isEmpty()) {
            if (detail.length() > 0) detail.append(" · ");
            detail.append(booking.getTreatment().trim());
        }
        String when = "";
        if (booking.getSlotStart() != null) {
            when = DateTimeFormatter.ofPattern("d MMM h:mm a")
                    .withZone(ZONE).format(booking.getSlotStart());
        } else if (booking.getPreferredDate() != null && !booking.getPreferredDate().trim().isEmpty()) {
            when = booking.getPreferredDate().trim()
                    + (booking.getPreferredTime() == null ? "" : " " + booking.getPreferredTime().trim());
        }
        if (!when.isEmpty()) {
            if (detail.length() > 0) detail.append(" · ");
            detail.append(when);
        }
        return detail.toString();
    }

    static String paymentDetail(CustomerPayment payment) {
        StringBuilder detail = new StringBuilder();
        if (payment.getCustomerName() != null && !payment.getCustomerName().trim().isEmpty()) {
            detail.append(payment.getCustomerName().trim());
        }
        String amount = "RM" + String.format(java.util.Locale.US, "%.2f",
                payment.getAmountSen() / 100.0);
        if (detail.length() > 0) detail.append(" \u00b7 ");
        detail.append(amount);
        if (payment.getTitle() != null && !payment.getTitle().trim().isEmpty()) {
            detail.append(" \u00b7 ").append(payment.getTitle().trim());
        }
        return detail.toString();
    }

    static String clip(String value, int max) {
        if (value == null) return "";
        String clean = value.replaceAll("\\s+", " ").trim();
        return clean.length() <= max ? clean : clean.substring(0, max - 1) + "…";
    }

    static class Event {
        final Long tenantId;
        final String type;
        final String dedupeKey;
        final String detail;
        final String url;

        Event(Long tenantId, String type, String dedupeKey, String detail, String url) {
            this.tenantId = tenantId;
            this.type = type;
            this.dedupeKey = dedupeKey;
            this.detail = detail;
            this.url = url;
        }
    }
}
