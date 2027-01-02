package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.PendingAction;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PendingActionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Guarded booking action. After YES, capacity/duration are checked under the
 * calendar lock: auto-book only when tenant flow allows and capacity is
 * available; full/clash/unknown duration goes to the team for an alternative.
 */
@Service
public class AgentActionService {

    private final PendingActionRepository pendingActionRepository;
    private final BookingRequestRepository bookingRequestRepository;
    private final LeadRepository leadRepository;
    private final FunnelTrackingService funnelTrackingService;
    private final AppProperties appProperties;
    private BookingAvailabilityService bookingAvailabilityService;
    private BookingCalendarService bookingCalendarService;
    private GoogleCalendarService googleCalendarService;
    private CustomerPaymentService customerPayments;
    private ConversationService conversationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBookingCalendarService(BookingCalendarService s) { this.bookingCalendarService = s; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setGoogleCalendarService(GoogleCalendarService s) { this.googleCalendarService = s; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCustomerPayments(CustomerPaymentService s) { this.customerPayments = s; }
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setConversationService(ConversationService s) { this.conversationService = s; }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBookingAvailabilityService(BookingAvailabilityService bookingAvailabilityService) {
        this.bookingAvailabilityService = bookingAvailabilityService;
    }

    private boolean preferenceTooSoon(Lead lead) {
        return bookingAvailabilityService != null && bookingAvailabilityService.preferenceTooSoon(
                lead.getPreferredDay(), lead.getPreferredTime(), Instant.now());
    }

    public AgentActionService(PendingActionRepository pendingActionRepository,
                              BookingRequestRepository bookingRequestRepository,
                              LeadRepository leadRepository,
                              FunnelTrackingService funnelTrackingService,
                              AppProperties appProperties) {
        this.pendingActionRepository = pendingActionRepository;
        this.bookingRequestRepository = bookingRequestRepository;
        this.leadRepository = leadRepository;
        this.funnelTrackingService = funnelTrackingService;
        this.appProperties = appProperties;
    }

    public static final class Outcome {
        /** Reply to send to the customer, or null when no action applied. */
        public final String reply;
        /** True when a pending-team-confirmation booking request was created. */
        public final boolean requestCreated;

        Outcome(String reply, boolean requestCreated) {
            this.reply = reply;
            this.requestCreated = requestCreated;
        }
    }

    /**
     * If a booking-preference proposal is awaiting the customer's YES/NO,
     * interpret this message. YES only confirms the customer's preference:
     * it creates a booking request pending team confirmation — it does NOT
     * confirm the booking. Returns null when there is no live proposal or
     * the message is neither YES nor NO, so normal bot handling continues.
     */
    @Transactional
    public Outcome handleConfirmation(Tenant tenant, Lead lead, String text, String locale) {
        if (tenant == null || lead == null || text == null) {
            return null;
        }
        PendingAction pending = pendingActionRepository
                .findFirstByTenantIdAndWaUserAndStatusOrderByIdDesc(
                        tenant.getId(), lead.getWaUser(), PendingAction.STATUS_PENDING)
                .orElse(null);
        if (pending == null) {
            return null;
        }
        if (pending.getExpiresAt() != null && pending.getExpiresAt().isBefore(Instant.now())) {
            pending.setStatus(PendingAction.STATUS_EXPIRED);
            pendingActionRepository.save(pending);
            return null;
        }
        if (isDecline(text)) {
            pending.setStatus(PendingAction.STATUS_CANCELLED);
            pendingActionRepository.save(pending);
            return new Outcome(declineMessage(locale), false);
        }
        if (!isConfirm(text)) {
            return null;
        }
        if (preferenceTooSoon(lead)) {
            pending.setStatus(PendingAction.STATUS_CANCELLED);
            pendingActionRepository.save(pending);
            return new Outcome(tooSoonMessage(locale), false);
        }
        // Customer confirmed their preference only. Create a request for the
        // team to confirm/reject — never a confirmed booking, no slot held.
        // One pending request per lead + treatment: reuse the waiting row.
        String wantTreatment = pending.getTreatment() != null
                ? pending.getTreatment() : lead.getInterestTreatment();
        BookingRequest booking = null;
        for (BookingRequest open : bookingRequestRepository
                .findByTenantIdAndWaUserAndStatusInOrderByCreatedAtDesc(
                        tenant.getId(), lead.getWaUser(),
                        ConversationService.OPEN_BOOKING_STATUSES)) {
            String have = ConversationService.normalizeTreatment(open.getTreatment());
            if (have.isEmpty()
                    || have.equals(ConversationService.normalizeTreatment(wantTreatment))) {
                booking = open;
                break;
            }
        }
        if (booking == null) {
            booking = new BookingRequest();
            booking.setTenantId(tenant.getId());
            booking.setWaUser(lead.getWaUser());
            booking.setBranchId(lead.getBranchId());
        }
        booking.setName(lead.getName());
        booking.setPhone(lead.getPhone());
        booking.setTreatment(pending.getTreatment() != null
                ? pending.getTreatment() : lead.getInterestTreatment());
        if (lead.getPreferredDay() != null && !lead.getPreferredDay().trim().isEmpty()) {
            booking.setPreferredDate(lead.getPreferredDay());
        }
        if (lead.getPreferredTime() != null && !lead.getPreferredTime().trim().isEmpty()) {
            booking.setPreferredTime(lead.getPreferredTime());
        }
        booking.setVisitType(lead.getVisitType());
        booking.setSlotStart(null);
        booking.setSlotEnd(null);
        booking.setHoldExpiresAt(null);
        boolean confirmed = false;
        boolean unknownDuration = false;
        boolean calendarOn = bookingCalendarService != null && bookingCalendarService.enabled(tenant);
        if (calendarOn) {
            BookingCalendarService.DurationPlan plan =
                    bookingCalendarService.durationPlan(tenant, booking.getTreatment());
            unknownDuration = !plan.known;
            if (plan.known) {
                Instant slot = bookingCalendarService.resolveRealSlot(tenant,
                        booking.getPreferredDate(), booking.getPreferredTime(),
                        plan.firstServiceId(), null, booking.getBranchId(), plan);
                if (slot != null && bookingCalendarService.holdSlot(tenant, booking, slot,
                        plan.firstServiceId(), null, booking.getBranchId(), plan, false)) {
                    confirmed = bookingCalendarService.autoBookIfAvailable(tenant);
                } else {
                    booking.setSlotStart(null);
                    booking.setSlotEnd(null);
                    booking.setHoldExpiresAt(null);
                }
            }
        }
        booking.setStatus(confirmed ? BookingRequest.CONFIRMED : BookingRequest.SENT_TO_RECEPTIONIST);
        if (confirmed) booking.setHoldExpiresAt(null);
        booking.setNotifiedVia("dashboard");
        if (booking.getSentAt() == null) {
            booking.setSentAt(Instant.now());
        }
        booking = bookingRequestRepository.save(booking);
        if (confirmed && googleCalendarService != null) {
            googleCalendarService.pushEvent(tenant, booking);
            booking = bookingRequestRepository.save(booking);
        }
        if (conversationService != null) {
            conversationService.notifyStaff(tenant, confirmed
                    ? "CONFIRMED booking (auto-booked, capacity available) · " + booking.getTreatment()
                    : unknownDuration
                    ? "Booking request (duration unknown — team to check and confirm alternative)"
                    : calendarOn && booking.getSlotStart() == null
                    ? "Booking request (slot full/unavailable — team to confirm alternative or manual override)"
                    : "Booking request (held/not confirmed — team to confirm)");
        }

        pending.setStatus(PendingAction.STATUS_REQUEST_SENT);
        pendingActionRepository.save(pending);

        if (lead.getStatus() != LeadStatus.BOOKED && lead.getStatus() != LeadStatus.CONVERTED) {
            lead.setStatus(LeadStatus.BOOKING_REQUESTED);
        }
        lead.setLastMessageAt(Instant.now());
        leadRepository.save(lead);
        funnelTrackingService.trackBooking(tenant, lead.getWaUser(),
                booking.getTreatment(), tenant.getLocale());

        String reply = confirmed
                ? confirmedMessage(locale, preferenceLabel(lead))
                : requestReceivedMessage(locale, preferenceLabel(lead));
        if (confirmed && customerPayments != null) {
            try {
                String deposit = customerPayments.onBookingConfirmed(tenant, booking);
                if (deposit != null && !deposit.trim().isEmpty()) reply = reply + "\n\n" + deposit;
            } catch (RuntimeException ignored) {
                // Deposit rule failure never un-confirms the booking.
            }
        }
        return new Outcome(reply, true);
    }

    /**
     * Propose sending the customer's preferred day/time to the team for
     * confirmation. Does not check or promise availability (Antcore is not
     * integrated with the real booking system). Returns null to fall
     * through to the existing booking-intake/handover path when no
     * preference has been collected yet.
     */
    @Transactional
    public Outcome proposeBooking(Tenant tenant, Lead lead, String locale) {
        if (tenant == null || lead == null) {
            return null;
        }
        String day = lead.getPreferredDay();
        String time = lead.getPreferredTime();
        if ((day == null || day.trim().isEmpty()) && (time == null || time.trim().isEmpty())) {
            return null;
        }
        if (preferenceTooSoon(lead)) {
            return new Outcome(tooSoonMessage(locale), false);
        }
        // Replace any older live proposal for this customer.
        pendingActionRepository
                .findFirstByTenantIdAndWaUserAndStatusOrderByIdDesc(
                        tenant.getId(), lead.getWaUser(), PendingAction.STATUS_PENDING)
                .ifPresent(old -> {
                    old.setStatus(PendingAction.STATUS_CANCELLED);
                    pendingActionRepository.save(old);
                });
        PendingAction pending = new PendingAction();
        pending.setTenantId(tenant.getId());
        pending.setWaUser(lead.getWaUser());
        pending.setType(PendingAction.TYPE_BOOKING);
        pending.setStatus(PendingAction.STATUS_PENDING);
        pending.setSlotStart(null);
        pending.setTreatment(lead.getInterestTreatment());
        int ttl = Math.max(1, appProperties.getIntelligence().getPendingActionTtlMinutes());
        pending.setExpiresAt(Instant.now().plus(ttl, ChronoUnit.MINUTES));
        pendingActionRepository.save(pending);
        return new Outcome(proposalMessage(locale, preferenceLabel(lead),
                bookingCalendarService != null && bookingCalendarService.autoBookIfAvailable(tenant)), false);
    }

    static String tooSoonMessage(String locale) {
        if ("ms".equals(locale)) {
            return "Maaf, tempahan mesti dibuat sekurang-kurangnya 2 jam lebih awal. "
                    + "Boleh pilih masa yang lebih lewat?";
        }
        if ("zh".equals(locale)) {
            return "抱歉，预约必须至少提前 2 小时。可以选择更晚的时间吗？";
        }
        return "Sorry, bookings must be made at least 2 hours ahead. "
                + "Could you pick a later time?";
    }

    static String preferenceLabel(Lead lead) {
        String day = lead == null || lead.getPreferredDay() == null ? "" : lead.getPreferredDay().trim();
        String time = lead == null || lead.getPreferredTime() == null ? "" : lead.getPreferredTime().trim();
        return (day + " " + time).trim();
    }

    static boolean isConfirm(String text) {
        String t = normalize(text);
        return t.equals("yes") || t.equals("ya") || t.equals("yep") || t.equals("yeah")
                || t.equals("confirm") || t.equals("confirmed") || t.equals("ok") || t.equals("okay")
                || t.equals("boleh") || t.equals("setuju") || t.equals("baik")
                || t.equals("确认") || t.equals("好的") || t.equals("可以") || t.equals("是")
                || t.equals("yes please") || t.equals("ya boleh") || t.equals("confirm please");
    }

    static boolean isDecline(String text) {
        String t = normalize(text);
        return t.equals("no") || t.equals("nope") || t.equals("cancel") || t.equals("tak nak")
                || t.equals("tidak") || t.equals("batal") || t.equals("不要") || t.equals("取消")
                || t.startsWith("no ") || t.startsWith("cancel ");
    }

    private static String normalize(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[.!。！]+$", "").trim();
    }

    static String confirmedMessage(String locale, String preference) {
        String when = preference == null || preference.isEmpty() ? "" : " (" + preference + ")";
        if ("ms".equals(locale)) return "Tempahan anda" + when + " telah disahkan. Jumpa nanti!";
        if ("zh".equals(locale)) return "您的预约" + when + "已确认。到时见！";
        return "Your booking" + when + " is confirmed. See you then!";
    }

    static String proposalMessage(String locale, String preference) {
        return proposalMessage(locale, preference, false);
    }

    static String proposalMessage(String locale, String preference, boolean autoBook) {
        String when = preference == null || preference.isEmpty() ? "" : " (" + preference + ")";
        if (autoBook) {
            if ("ms".equals(locale)) return "Anda mahu tempahan" + when + "? Balas YES — jika kapasiti masih ada, sistem akan sahkan terus; jika penuh, pasukan kami akan cadangkan masa lain. Balas NO untuk batalkan.";
            if ("zh".equals(locale)) return "您希望预约" + when + "吗？回复 YES——如仍有容量，系统会直接确认；如已满，我们的团队会建议其他时间。回复 NO 取消。";
            return "Would you like us to book" + when + " for you? Reply YES — if capacity is available, the system will confirm it straight away; if full, our team will suggest another time. Reply NO to cancel.";
        }
        if ("ms".equals(locale)) {
            return "Anda mahu tempahan" + when + "? Balas YES dan saya akan hantar permintaan ini "
                    + "kepada pasukan kami untuk sahkan ketersediaan — ia belum disahkan lagi. "
                    + "Balas NO untuk batalkan.";
        }
        if ("zh".equals(locale)) {
            return "您希望预约" + when + "吗？回复 YES，我会把这个请求发给我们的团队确认是否有空位"
                    + "——目前尚未确认。回复 NO 取消。";
        }
        return "Would you like us to request" + when + " for you? Reply YES and I'll send this "
                + "request to our team to confirm availability — it is not confirmed yet. "
                + "Reply NO to cancel.";
    }

    static String requestReceivedMessage(String locale, String preference) {
        String when = preference == null || preference.isEmpty() ? "" : " (" + preference + ")";
        if ("ms".equals(locale)) {
            return "Terima kasih — permintaan tempahan anda" + when + " telah diterima. "
                    + "Pasukan kami akan sahkan ketersediaan dan balas di sini. "
                    + "Ia belum disahkan lagi.";
        }
        if ("zh".equals(locale)) {
            return "谢谢——我们已收到您的预约请求" + when + "。我们的团队会确认是否有空位，"
                    + "并在这里回复您。目前尚未确认。";
        }
        return "Thanks — your booking request" + when + " has been received. "
                + "Our team will confirm availability and reply here. "
                + "It is not confirmed yet.";
    }

    private static String declineMessage(String locale) {
        if ("ms".equals(locale)) {
            return "Baik, permintaan itu dibatalkan. Beritahu saya jika anda mahu masa lain.";
        }
        if ("zh".equals(locale)) {
            return "好的，已取消该请求。如果想改其他时间，请告诉我。";
        }
        return "No problem, I've cancelled that request. Let me know if you'd like another time.";
    }
}
