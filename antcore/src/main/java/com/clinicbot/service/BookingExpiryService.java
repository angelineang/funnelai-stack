package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/**
 * Auto-expires waiting booking requests whose time is more than 1 hour in
 * the past, so Mobile / CRM / calendar waiting lists and counts never carry
 * stale rows (2026-12-23: Dec 6 / Dec 12 requests still "waiting").
 *
 * Expiry basis, in order: held slot start; the customer's explicit preferred
 * date+time; a stated date with no time (end of that day); otherwise the
 * request timestamp for dateless requests. A future preferred booking never
 * expires just because the request was made long ago.
 *
 * The customer is told in their own chat only when the expiry is recent
 * (basis within the last 24h) — clearing an old backlog must not spam people
 * about appointments from weeks ago.
 */
@Service
public class BookingExpiryService {

    private static final Logger log = LoggerFactory.getLogger(BookingExpiryService.class);
    static final List<String> WAITING = Arrays.asList(
            BookingRequest.COLLECTING, BookingRequest.SENT_TO_RECEPTIONIST);

    private final BookingRequestRepository bookingRepo;
    private final LeadRepository leadRepo;
    private final TenantRepository tenantRepo;
    private final BookingAvailabilityService availability;
    private final ObjectProvider<ConversationService> conversationProvider;

    public BookingExpiryService(BookingRequestRepository bookingRepo,
                                LeadRepository leadRepo,
                                TenantRepository tenantRepo,
                                BookingAvailabilityService availability,
                                ObjectProvider<ConversationService> conversationProvider) {
        this.bookingRepo = bookingRepo;
        this.leadRepo = leadRepo;
        this.tenantRepo = tenantRepo;
        this.availability = availability;
        this.conversationProvider = conversationProvider;
    }

    @Scheduled(cron = "30 */5 * * * *")
    public void expireStaleScheduled() {
        try {
            expireStale(null, Instant.now());
        } catch (Exception ex) {
            log.error("Booking expiry job failed", ex);
        }
    }

    /** Expire stale waiting requests for one tenant (null = all). Returns count. */
    @Transactional
    public int expireStale(Long tenantId, Instant now) {
        Instant at = now == null ? Instant.now() : now;
        List<BookingRequest> waiting = tenantId == null
                ? bookingRepo.findByStatusInOrderByCreatedAtAsc(WAITING)
                : bookingRepo.findByTenantIdAndStatusInOrderByCreatedAtAsc(tenantId, WAITING);
        int expired = 0;
        for (BookingRequest b : waiting) {
            Instant basis = expiryBasis(b);
            if (basis == null) continue;
            if (!basis.isBefore(at.minusSeconds(
                    BookingAvailabilityService.EXPIRE_AFTER_HOURS * 3600L))) continue;
            b.setStatus(BookingRequest.EXPIRED);
            b.setExpiredAt(at);
            b.setHoldExpiresAt(null);
            bookingRepo.save(b);
            expired++;
            Lead lead = leadRepo.findByTenantIdAndWaUser(b.getTenantId(), b.getWaUser())
                    .orElse(null);
            if (lead != null && lead.getStatus() == LeadStatus.BOOKING_REQUESTED) {
                lead.setStatus(LeadStatus.INTERESTED);
                leadRepo.save(lead);
            }
            // Notify only fresh expiries, never the old backlog.
            if (basis.isAfter(at.minusSeconds(24L * 3600L))) {
                notifyCustomer(b);
            }
        }
        if (expired > 0) log.info("Auto-expired {} stale waiting booking(s)", expired);
        return expired;
    }

    /** The instant this waiting request is judged against, or null = keep. */
    Instant expiryBasis(BookingRequest b) {
        if (b.getSlotStart() != null) return b.getSlotStart();
        Instant preferred = availability.preferredInstant(
                b.getPreferredDate(), b.getPreferredTime());
        if (preferred != null) return preferred;
        BookingAvailabilityService.ParsedHint parsed = availability.parseDetail(
                b.getPreferredDate(), b.getPreferredTime(),
                LocalDate.now(BookingAvailabilityService.ZONE));
        if (parsed != null && parsed.dateMentioned) {
            // Stated day, no time: expires after that day is over (+1h rule
            // applies on top of end-of-day).
            return parsed.dateTime.toLocalDate().plusDays(1)
                    .atStartOfDay(BookingAvailabilityService.ZONE).toInstant();
        }
        // Dateless request already sent to the team: judged by when it was
        // sent/created. A still-collecting intake is never killed by age.
        if (!BookingRequest.SENT_TO_RECEPTIONIST.equals(b.getStatus())) return null;
        return b.getSentAt() != null ? b.getSentAt() : b.getCreatedAt();
    }

    private void notifyCustomer(BookingRequest b) {
        try {
            Tenant tenant = tenantRepo.findById(b.getTenantId()).orElse(null);
            ConversationService conversation = conversationProvider.getIfAvailable();
            if (tenant == null || conversation == null) return;
            String when = b.getSlotStart() != null
                    ? availability.formatSlot(b.getSlotStart())
                    : ((b.getPreferredDate() == null ? "" : b.getPreferredDate().trim())
                            + " " + (b.getPreferredTime() == null ? ""
                                    : b.getPreferredTime().trim())).trim();
            String text = "Sorry, your booking request"
                    + (when.isEmpty() ? "" : " for " + when)
                    + " has expired because the team could not confirm it in time. "
                    + "Please send a new day and time at least 2 hours from now "
                    + "if you still want to book.";
            conversation.staffReply(tenant, b.getWaUser(), text, false);
        } catch (RuntimeException ex) {
            log.warn("Booking expiry notice failed for {}: {}", b.getWaUser(), ex.getMessage());
        }
    }
}
