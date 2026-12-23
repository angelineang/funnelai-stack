package com.clinicbot.config;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.BookingAvailabilityService;
import com.clinicbot.service.GoogleCalendarService;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookingSlotRepairRunnerTest {

    private Tenant tenant() {
        Tenant tenant = new Tenant();
        tenant.setId(1L);
        tenant.setCode("nuvo");
        return tenant;
    }

    private BookingRequest angelineWrongSlot() {
        BookingRequest booking = new BookingRequest();
        booking.setId(42L);
        booking.setTenantId(1L);
        booking.setWaUser("60122");
        booking.setName("Angeline Ang");
        booking.setTreatment("skin booster");
        booking.setStatus(BookingRequest.CONFIRMED);
        booking.setPreferredDate("Wednesday (2026-12-27)");
        booking.setPreferredTime("2pm");
        // Wrong stored event: Wed 23 Dec 2026 12:00pm KL.
        Instant wrong = LocalDateTime.of(2026, 12, 23, 12, 0)
                .atZone(BookingAvailabilityService.ZONE).toInstant();
        booking.setSlotStart(wrong);
        booking.setSlotEnd(wrong.plusSeconds(3600));
        booking.setGoogleEventId("evt-1");
        booking.setRemindedAt(Instant.now());
        return booking;
    }

    @Test
    void migratesConfirmedDec27BookingAndPatchesGoogle() {
        TenantRepository tenants = mock(TenantRepository.class);
        BookingRequestRepository bookings = mock(BookingRequestRepository.class);
        LeadRepository leads = mock(LeadRepository.class);
        GoogleCalendarService google = mock(GoogleCalendarService.class);
        BookingAvailabilityService availability = new BookingAvailabilityService(bookings);
        Tenant tenant = tenant();
        BookingRequest booking = angelineWrongSlot();

        when(bookings.findByTenantIdAndStatusAndSlotStartGreaterThanEqualAndSlotStartLessThan(
                any(), any(), any(), any())).thenReturn(Collections.<BookingRequest>emptyList());
        when(bookings.save(any(BookingRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        BookingSlotRepairRunner runner =
                new BookingSlotRepairRunner(tenants, bookings, leads, availability, google);
        assertTrue(runner.repair(tenant, booking));

        assertEquals(LocalDateTime.of(2026, 12, 27, 14, 0),
                booking.getSlotStart().atZone(BookingAvailabilityService.ZONE).toLocalDateTime());
        // Original 60-minute duration preserved.
        assertEquals(LocalDateTime.of(2026, 12, 27, 15, 0),
                booking.getSlotEnd().atZone(BookingAvailabilityService.ZONE).toLocalDateTime());
        assertNull(booking.getRemindedAt());
        verify(google, times(1)).pushEvent(tenant, booking);

        // Idempotent: second run is a no-op, no second Google patch.
        assertFalse(runner.repair(tenant, booking));
        verify(google, times(1)).pushEvent(tenant, booking);
    }

    @Test
    void confirmedBookingWithNoSlotGetsExactRequestedSlot() {
        BookingRequestRepository bookings = mock(BookingRequestRepository.class);
        GoogleCalendarService google = mock(GoogleCalendarService.class);
        BookingAvailabilityService availability = new BookingAvailabilityService(bookings);
        Tenant tenant = tenant();
        BookingRequest booking = angelineWrongSlot();
        booking.setSlotStart(null);
        booking.setSlotEnd(null);
        when(bookings.findByTenantIdAndStatusAndSlotStartGreaterThanEqualAndSlotStartLessThan(
                any(), any(), any(), any())).thenReturn(Collections.<BookingRequest>emptyList());
        when(bookings.save(any(BookingRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        BookingSlotRepairRunner runner = new BookingSlotRepairRunner(
                mock(TenantRepository.class), bookings, mock(LeadRepository.class),
                availability, google);
        assertTrue(runner.repair(tenant, booking));
        assertEquals(LocalDateTime.of(2026, 12, 27, 14, 0),
                booking.getSlotStart().atZone(BookingAvailabilityService.ZONE).toLocalDateTime());
        verify(google, times(1)).pushEvent(tenant, booking);
    }

    @Test
    void pendingPreferenceOnlyRequestIsLeftAlone() {
        BookingRequestRepository bookings = mock(BookingRequestRepository.class);
        GoogleCalendarService google = mock(GoogleCalendarService.class);
        BookingAvailabilityService availability = new BookingAvailabilityService(bookings);
        BookingRequest booking = angelineWrongSlot();
        booking.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
        booking.setSlotStart(null);
        booking.setSlotEnd(null);

        BookingSlotRepairRunner runner = new BookingSlotRepairRunner(
                mock(TenantRepository.class), bookings, mock(LeadRepository.class),
                availability, google);
        assertFalse(runner.repair(tenant(), booking));
        assertNull(booking.getSlotStart());
        verify(google, never()).pushEvent(any(Tenant.class), any(BookingRequest.class));
    }

    @Test
    void vaguePreferenceDoesNotMoveExistingSlot() {
        BookingRequestRepository bookings = mock(BookingRequestRepository.class);
        BookingAvailabilityService availability = new BookingAvailabilityService(bookings);
        BookingRequest booking = angelineWrongSlot();
        booking.setPreferredDate("Wednesday");
        booking.setPreferredTime("afternoon");
        Instant before = booking.getSlotStart();

        BookingSlotRepairRunner runner = new BookingSlotRepairRunner(
                mock(TenantRepository.class), bookings, mock(LeadRepository.class),
                availability, mock(GoogleCalendarService.class));
        assertFalse(runner.repair(tenant(), booking));
        assertEquals(before, booking.getSlotStart());
    }
}
