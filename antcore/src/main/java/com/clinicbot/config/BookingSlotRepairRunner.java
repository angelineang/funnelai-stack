package com.clinicbot.config;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.BookingAvailabilityService;
import com.clinicbot.service.GoogleCalendarService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Repairs bookings whose slotStart contradicts the customer's explicit
 * requested date/time. 2026-12-23 bug: Angeline asked Wed 2026-12-27 2pm,
 * CRM showed 27 Dec 2pm confirmed, but the calendar event sat at
 * 23 Dec 12:00pm because the old parser read the weekday as today and the
 * "12" in 2026-12-27 as 12pm. The parser and confirm-click path are fixed;
 * this startup sweep migrates the already-wrong stored event (and patches
 * its Google Calendar event) without waiting for a re-confirm.
 *
 * Idempotent: only explicit date+time preferences that differ from the
 * stored slot are touched. Pending preference-only requests with no slot
 * (calendar off, team-confirm flow) are left alone. A confirmed booking
 * with no slot gets the exact requested slot so it appears on the calendar.
 * Conflicts with another confirmed booking are skipped for the team.
 */
@Component
@Order(110)
public class BookingSlotRepairRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(BookingSlotRepairRunner.class);

    private final TenantRepository tenantRepository;
    private final BookingRequestRepository bookingRepository;
    private final LeadRepository leadRepository;
    private final BookingAvailabilityService availability;
    private final GoogleCalendarService googleCalendarService;

    public BookingSlotRepairRunner(TenantRepository tenantRepository,
                                   BookingRequestRepository bookingRepository,
                                   LeadRepository leadRepository,
                                   BookingAvailabilityService availability,
                                   GoogleCalendarService googleCalendarService) {
        this.tenantRepository = tenantRepository;
        this.bookingRepository = bookingRepository;
        this.leadRepository = leadRepository;
        this.availability = availability;
        this.googleCalendarService = googleCalendarService;
    }

    @Override
    public void run(String... args) {
        try {
            int repaired = repairAll();
            if (repaired > 0) {
                log.info("Booking slot repair corrected {} booking(s) to the "
                        + "customer's explicit requested date/time.", repaired);
            }
        } catch (RuntimeException ex) {
            log.warn("Booking slot repair skipped: {}", ex.getMessage());
        }
    }

    int repairAll() {
        int repaired = 0;
        for (Tenant tenant : tenantRepository.findAll()) {
            List<BookingRequest> bookings =
                    bookingRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
            for (BookingRequest booking : bookings) {
                try {
                    if (repair(tenant, booking)) {
                        repaired++;
                    }
                } catch (RuntimeException ex) {
                    log.warn("Booking slot repair skipped booking {}: {}",
                            booking.getId(), ex.getMessage());
                }
            }
        }
        return repaired;
    }

    boolean repair(Tenant tenant, BookingRequest booking) {
        if (booking == null || BookingRequest.REJECTED.equals(booking.getStatus())
                || BookingRequest.SUPERSEDED.equals(booking.getStatus())) {
            return false;
        }
        boolean confirmed = BookingRequest.CONFIRMED.equals(booking.getStatus());
        if (booking.getSlotStart() == null && !confirmed) {
            return false; // preference-only request: no slot promised/held
        }
        String preferredDate = booking.getPreferredDate();
        String preferredTime = booking.getPreferredTime();
        if (blank(preferredDate) || blank(preferredTime)) {
            Lead lead = booking.getWaUser() == null ? null
                    : leadRepository.findByTenantIdAndWaUser(tenant.getId(), booking.getWaUser())
                            .orElse(null);
            if (lead != null) {
                if (blank(preferredDate)) preferredDate = lead.getPreferredDay();
                if (blank(preferredTime)) preferredTime = lead.getPreferredTime();
            }
        }
        BookingAvailabilityService.ParsedHint requested = availability.parseDetail(
                preferredDate, preferredTime, LocalDate.now(BookingAvailabilityService.ZONE));
        if (requested == null || !requested.explicitDate || !requested.explicitTime) {
            return false;
        }
        Instant exact = requested.dateTime.atZone(BookingAvailabilityService.ZONE).toInstant();
        if (exact.equals(booking.getSlotStart())) {
            return false;
        }
        if (availability.slotTaken(tenant.getId(), exact, booking.getId())) {
            log.warn("Booking slot repair: booking {} requested {} but that slot is "
                    + "already confirmed for another booking; left for the team",
                    booking.getId(), availability.formatSlot(exact));
            return false;
        }
        long durationSeconds = 30L * 60L;
        if (booking.getSlotStart() != null && booking.getSlotEnd() != null
                && booking.getSlotEnd().isAfter(booking.getSlotStart())) {
            durationSeconds = booking.getSlotEnd().getEpochSecond()
                    - booking.getSlotStart().getEpochSecond();
        }
        Instant wrong = booking.getSlotStart();
        booking.setSlotStart(exact);
        booking.setSlotEnd(exact.plusSeconds(durationSeconds));
        booking.setRemindedAt(null);
        if (confirmed) {
            booking.setHoldExpiresAt(null);
        }
        bookingRepository.save(booking);
        if (confirmed && googleCalendarService != null) {
            // Patches the existing Google event in place (or creates it).
            googleCalendarService.pushEvent(tenant, booking);
            bookingRepository.save(booking);
        }
        log.info("Booking slot repair: booking {} {} -> {}",
                booking.getId(),
                wrong == null ? "no slot" : availability.formatSlot(wrong),
                availability.formatSlot(exact));
        return true;
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
