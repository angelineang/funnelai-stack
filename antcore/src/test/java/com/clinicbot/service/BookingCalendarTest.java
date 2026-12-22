package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.BookingServiceItem;
import com.clinicbot.domain.CalendarBlackout;
import com.clinicbot.domain.GoogleBusyBlock;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WorkingHours;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.BookingResourceRepository;
import com.clinicbot.repository.BookingServiceItemRepository;
import com.clinicbot.repository.CalendarBlackoutRepository;
import com.clinicbot.repository.GoogleBusyBlockRepository;
import com.clinicbot.repository.WorkingHoursRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class BookingCalendarTest {

    private final BookingServiceItemRepository serviceRepo = mock(BookingServiceItemRepository.class);
    private final BookingResourceRepository resourceRepo = mock(BookingResourceRepository.class);
    private final WorkingHoursRepository hoursRepo = mock(WorkingHoursRepository.class);
    private final CalendarBlackoutRepository blackoutRepo = mock(CalendarBlackoutRepository.class);
    private final GoogleBusyBlockRepository busyRepo = mock(GoogleBusyBlockRepository.class);
    private final BookingRequestRepository bookingRepo = mock(BookingRequestRepository.class);
    private final BookingCalendarService calendar = new BookingCalendarService(
            serviceRepo, resourceRepo, hoursRepo, blackoutRepo, busyRepo, bookingRepo,
            new BookingAvailabilityService(bookingRepo));

    private Tenant tenant(boolean enabled) {
        Tenant t = new Tenant();
        t.setId(7L);
        t.setCode("demo");
        t.setCalendarEnabled(enabled);
        t.setCalendarSlotMinutes(30);
        return t;
    }

    private LocalDate nextMonday() {
        LocalDate d = LocalDate.now(BookingCalendarService.ZONE).plusDays(1);
        while (d.getDayOfWeek().getValue() != 1) d = d.plusDays(1);
        return d;
    }

    private void stubHours() {
        List<WorkingHours> hours = new ArrayList<WorkingHours>();
        for (int dow = 1; dow <= 7; dow++) {
            WorkingHours h = new WorkingHours();
            h.setTenantId(7L);
            h.setDayOfWeek(dow);
            h.setOpenTime("10:00");
            h.setCloseTime("12:00");
            h.setClosed(dow == 7);
            hours.add(h);
        }
        when(hoursRepo.findByTenantIdOrderByDayOfWeekAsc(7L)).thenReturn(hours);
        when(resourceRepo.findByTenantIdOrderByNameAsc(7L)).thenReturn(Collections.emptyList());
        when(serviceRepo.findByTenantIdOrderByNameAsc(7L)).thenReturn(Collections.emptyList());
        when(blackoutRepo.findByTenantIdOrderByStartAtAsc(7L)).thenReturn(Collections.emptyList());
        when(busyRepo.findByTenantIdAndEndAtAfterAndStartAtBefore(eq(7L), any(), any()))
                .thenReturn(Collections.emptyList());
        when(bookingRepo.findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                eq(7L), any(), any(), any())).thenReturn(Collections.emptyList());
    }

    private Instant at(LocalDate date, int hour, int minute) {
        return LocalDateTime.of(date, LocalTime.of(hour, minute))
                .atZone(BookingCalendarService.ZONE).toInstant();
    }

    @Test
    public void disabledCalendarOffersNoRealSlots() {
        stubHours();
        assertTrue(calendar.availableSlots(tenant(false), nextMonday(), null, null).isEmpty());
    }

    @Test
    public void slotsRespectHoursAndDuration() {
        stubHours();
        List<Instant> slots = calendar.availableSlots(tenant(true), nextMonday(), null, null);
        // 10:00-12:00, 30m step + 30m duration
        assertEquals(4, slots.size());
        assertEquals(at(nextMonday(), 10, 0), slots.get(0));
    }

    @Test
    public void heldBlackoutAndGoogleBusyBlockSlots() {
        stubHours();
        LocalDate monday = nextMonday();
        BookingRequest held = new BookingRequest();
        held.setId(1L);
        held.setTenantId(7L);
        held.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
        held.setSlotStart(at(monday, 10, 0));
        held.setSlotEnd(at(monday, 10, 30));
        held.setHoldExpiresAt(Instant.now().plusSeconds(3600));
        when(bookingRepo.findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                eq(7L), any(), any(), any())).thenReturn(Collections.singletonList(held));
        CalendarBlackout blackout = new CalendarBlackout();
        blackout.setTenantId(7L);
        blackout.setStartAt(at(monday, 11, 0));
        blackout.setEndAt(at(monday, 11, 30));
        when(blackoutRepo.findByTenantIdOrderByStartAtAsc(7L))
                .thenReturn(Collections.singletonList(blackout));
        GoogleBusyBlock busy = new GoogleBusyBlock();
        busy.setTenantId(7L);
        busy.setStartAt(at(monday, 11, 30));
        busy.setEndAt(at(monday, 12, 0));
        when(busyRepo.findByTenantIdAndEndAtAfterAndStartAtBefore(eq(7L), any(), any()))
                .thenReturn(Collections.singletonList(busy));

        List<Instant> slots = calendar.availableSlots(tenant(true), monday, null, null);
        assertEquals(Collections.singletonList(at(monday, 10, 30)), slots);
    }

    @Test
    public void expiredHoldFreesSlot() {
        stubHours();
        LocalDate monday = nextMonday();
        BookingRequest held = new BookingRequest();
        held.setId(1L);
        held.setTenantId(7L);
        held.setStatus(BookingRequest.SENT_TO_RECEPTIONIST);
        held.setSlotStart(at(monday, 10, 0));
        held.setSlotEnd(at(monday, 10, 30));
        held.setHoldExpiresAt(Instant.now().minusSeconds(60));
        when(bookingRepo.findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                eq(7L), any(), any(), any())).thenReturn(Collections.singletonList(held));
        assertTrue(calendar.availableSlots(tenant(true), monday, null, null).contains(at(monday, 10, 0)));
    }

    @Test
    public void holdSlotSetsEndAndExpiry() {
        stubHours();
        BookingServiceItem svc = new BookingServiceItem();
        svc.setId(3L);
        svc.setTenantId(7L);
        svc.setName("Facial");
        svc.setDurationMinutes(60);
        when(serviceRepo.findById(3L)).thenReturn(java.util.Optional.of(svc));
        BookingRequest booking = new BookingRequest();
        booking.setTenantId(7L);
        Instant start = at(nextMonday(), 10, 0);
        assertTrue(calendar.holdSlot(tenant(true), booking, start, 3L, null));
        assertEquals(start.plusSeconds(3600), booking.getSlotEnd());
        assertNotNull(booking.getHoldExpiresAt());
        assertFalse(booking.getHoldExpiresAt().isBefore(Instant.now()));
    }
}
