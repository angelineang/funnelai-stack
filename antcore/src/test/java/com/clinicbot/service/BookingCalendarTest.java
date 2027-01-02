package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.BookingResource;
import com.clinicbot.domain.CalendarCapacityOverride;
import com.clinicbot.domain.StaffShiftOverride;
import com.clinicbot.domain.BookingServiceItem;
import com.clinicbot.domain.CalendarBlackout;
import com.clinicbot.domain.GoogleBusyBlock;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WorkingHours;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.CalendarCapacityOverrideRepository;
import com.clinicbot.repository.StaffShiftOverrideRepository;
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

    private List<WorkingHours> stubbedHours;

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
        stubbedHours = hours;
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

    private void setBreak(int dow, String open, String close, String breakStart, String breakEnd) {
        for (WorkingHours h : stubbedHours) {
            if (h.getDayOfWeek() == dow) {
                h.setOpenTime(open); h.setCloseTime(close);
                h.setBreakStartTime(breakStart); h.setBreakEndTime(breakEnd);
            }
        }
    }

    @Test
    public void restHourExcludesOverlappingSlotsButNotExactEdges() {
        stubHours();
        // Mon 10:00-14:00, rest 11:00-12:00, 30m step + 30m duration.
        setBreak(1, "10:00", "14:00", "11:00", "12:00");
        List<Instant> slots = calendar.availableSlots(tenant(true), nextMonday(), null, null);
        // 10:00, 10:30 (ends exactly at rest start = free), 12:00 (starts at rest end),
        // 12:30, 13:00, 13:30. 11:00 and 11:30 are inside rest.
        assertEquals(6, slots.size());
        assertTrue(slots.contains(at(nextMonday(), 10, 30)));
        assertFalse(slots.contains(at(nextMonday(), 11, 0)));
        assertFalse(slots.contains(at(nextMonday(), 11, 30)));
        assertTrue(slots.contains(at(nextMonday(), 12, 0)));
    }

    @Test
    public void slotCrossingIntoRestIsNotFree() {
        stubHours();
        // 60m service: 10:30 slot would end 11:30, crossing rest start 11:00.
        setBreak(1, "10:00", "14:00", "11:00", "12:00");
        BookingServiceItem svc = new BookingServiceItem();
        svc.setId(3L); svc.setTenantId(7L); svc.setName("Facial"); svc.setDurationMinutes(60);
        when(serviceRepo.findById(3L)).thenReturn(java.util.Optional.of(svc));
        List<Instant> slots = calendar.availableSlots(tenant(true), nextMonday(), 3L, null);
        assertTrue(slots.contains(at(nextMonday(), 10, 0)));   // ends exactly 11:00
        assertFalse(slots.contains(at(nextMonday(), 10, 30))); // crosses into rest
        assertFalse(slots.contains(at(nextMonday(), 11, 0)));
        assertTrue(slots.contains(at(nextMonday(), 12, 0)));
    }

    @Test
    public void restAtOpenAndCloseEdges() {
        stubHours();
        setBreak(1, "10:00", "12:00", "10:00", "10:30");
        List<Instant> slots = calendar.availableSlots(tenant(true), nextMonday(), null, null);
        assertFalse(slots.contains(at(nextMonday(), 10, 0)));
        assertTrue(slots.contains(at(nextMonday(), 10, 30)));
        setBreak(1, "10:00", "12:00", "11:30", "12:00");
        slots = calendar.availableSlots(tenant(true), nextMonday(), null, null);
        assertTrue(slots.contains(at(nextMonday(), 11, 0)));  // ends exactly at rest start
        assertFalse(slots.contains(at(nextMonday(), 11, 30)));
    }

    @Test
    public void closedDayWithRestSetOffersNothingAndNoBreakHistoryUnchanged() {
        stubHours();
        LocalDate sunday = nextMonday().plusDays(6);
        setBreak(7, "10:00", "18:00", "13:00", "14:00");
        assertTrue(calendar.availableSlots(tenant(true), sunday, null, null).isEmpty());
        // History: rows with null break (pre-feature) behave exactly as before.
        assertEquals(4, calendar.availableSlots(tenant(true), nextMonday(), null, null).size());
    }

    @Test
    public void teamManualHoldDuringRestStillAllowed() {
        stubHours();
        setBreak(1, "10:00", "14:00", "11:00", "12:00");
        BookingRequest booking = new BookingRequest();
        booking.setTenantId(7L);
        // holdSlot is the team manual path; rest only gates bot-offered slots.
        assertTrue(calendar.holdSlot(tenant(true), booking, at(nextMonday(), 11, 0), null, null));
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

    private BookingRequest bookingAt(LocalDate date, int hour, String status, Long id) {
        BookingRequest b = new BookingRequest();
        b.setId(id);
        b.setTenantId(7L);
        b.setStatus(status);
        b.setSlotStart(at(date, hour, 0));
        b.setSlotEnd(at(date, hour, 30));
        if (BookingRequest.SENT_TO_RECEPTIONIST.equals(status)) {
            b.setHoldExpiresAt(Instant.now().plusSeconds(3600));
        }
        return b;
    }

    @Test
    public void capacityTwoAllowsSecondButNotThirdAndGoogleCounts() {
        stubHours();
        LocalDate monday = nextMonday();
        Tenant tenant = tenant(true);
        tenant.setCalendarCapacityPerSlot(2);
        when(bookingRepo.findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                eq(7L), any(), any(), any()))
                .thenReturn(Collections.singletonList(
                        bookingAt(monday, 10, BookingRequest.SENT_TO_RECEPTIONIST, 1L)));
        assertTrue(calendar.availableSlots(tenant, monday, null, null).contains(at(monday, 10, 0)));

        GoogleBusyBlock busy = new GoogleBusyBlock();
        busy.setTenantId(7L);
        busy.setStartAt(at(monday, 10, 0));
        busy.setEndAt(at(monday, 10, 30));
        when(busyRepo.findByTenantIdAndEndAtAfterAndStartAtBefore(eq(7L), any(), any()))
                .thenReturn(Collections.singletonList(busy));
        assertFalse(calendar.availableSlots(tenant, monday, null, null).contains(at(monday, 10, 0)));
    }

    @Test
    public void googleIntervalForOwnConfirmedBookingIsNotDoubleCounted() {
        stubHours();
        LocalDate monday = nextMonday();
        Tenant tenant = tenant(true);
        tenant.setCalendarCapacityPerSlot(2);
        BookingRequest confirmed = bookingAt(monday, 10, BookingRequest.CONFIRMED, 2L);
        confirmed.setGoogleEventId("google-event-1");
        when(bookingRepo.findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                eq(7L), any(), any(), any())).thenReturn(Collections.singletonList(confirmed));
        GoogleBusyBlock busy = new GoogleBusyBlock();
        busy.setTenantId(7L);
        busy.setStartAt(at(monday, 10, 0));
        busy.setEndAt(at(monday, 10, 30));
        when(busyRepo.findByTenantIdAndEndAtAfterAndStartAtBefore(eq(7L), any(), any()))
                .thenReturn(Collections.singletonList(busy));
        assertTrue(calendar.availableSlots(tenant, monday, null, null).contains(at(monday, 10, 0)));
    }

    @Test
    public void weekdayCapacityAndDateOverrideWinOverTenantDefault() {
        stubHours();
        LocalDate monday = nextMonday();
        for (WorkingHours h : stubbedHours) if (h.getDayOfWeek() == 1) h.setCapacityPerSlot(2);
        Tenant tenant = tenant(true);
        tenant.setCalendarCapacityPerSlot(1);
        when(bookingRepo.findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                eq(7L), any(), any(), any()))
                .thenReturn(Collections.singletonList(bookingAt(monday, 10, BookingRequest.CONFIRMED, 3L)));
        assertTrue(calendar.availableSlots(tenant, monday, null, null).contains(at(monday, 10, 0)));

        CalendarCapacityOverrideRepository overrides = mock(CalendarCapacityOverrideRepository.class);
        CalendarCapacityOverride override = new CalendarCapacityOverride();
        override.setTenantId(7L);
        override.setOverrideDate(monday);
        override.setCapacity(1);
        when(overrides.findByTenantIdAndOverrideDateOrderByIdAsc(7L, monday))
                .thenReturn(Collections.singletonList(override));
        BookingCalendarService withOverride = new BookingCalendarService(
                serviceRepo, resourceRepo, hoursRepo, blackoutRepo, busyRepo, bookingRepo,
                new BookingAvailabilityService(bookingRepo));
        withOverride.setCapacityOverrideRepo(overrides);
        assertFalse(withOverride.availableSlots(tenant, monday, null, null).contains(at(monday, 10, 0)));
    }

    @Test
    public void multipleTreatmentsSumDurationAndBufferUnknownDoesNotAutoBook() {
        stubHours();
        BookingServiceItem facial = new BookingServiceItem();
        facial.setId(3L); facial.setTenantId(7L); facial.setName("Facial");
        facial.setDurationMinutes(60); facial.setBufferMinutes(10);
        BookingServiceItem laser = new BookingServiceItem();
        laser.setId(4L); laser.setTenantId(7L); laser.setName("Laser");
        laser.setDurationMinutes(30); laser.setBufferMinutes(5);
        when(serviceRepo.findByTenantIdOrderByNameAsc(7L))
                .thenReturn(java.util.Arrays.asList(facial, laser));
        BookingCalendarService.DurationPlan plan =
                calendar.durationPlan(tenant(true), "Facial and Laser please");
        assertTrue(plan.known);
        assertEquals(90, plan.durationMinutes);
        assertEquals(15, plan.bufferMinutes);
        assertEquals("3,4", plan.serviceIdsCsv());
        assertFalse(calendar.durationPlan(tenant(true), "Unknown treatment").known);
        assertTrue(calendar.availableSlots(tenant(true), nextMonday(), null, null, null,
                calendar.durationPlan(tenant(true), "Unknown treatment")).isEmpty());
    }

    @Test
    public void rosterLeaveAndSkillsDeriveCapacity() {
        stubHours();
        LocalDate monday = nextMonday();
        BookingServiceItem facial = new BookingServiceItem();
        facial.setId(3L); facial.setTenantId(7L); facial.setName("Facial");
        facial.setDurationMinutes(30);
        when(serviceRepo.findByTenantIdOrderByNameAsc(7L)).thenReturn(Collections.singletonList(facial));
        when(serviceRepo.findById(3L)).thenReturn(java.util.Optional.of(facial));
        BookingResource skilled = new BookingResource();
        skilled.setId(11L); skilled.setTenantId(7L); skilled.setName("Aina"); skilled.setServiceIds("3");
        BookingResource unskilled = new BookingResource();
        unskilled.setId(12L); unskilled.setTenantId(7L); unskilled.setName("Ben"); unskilled.setServiceIds("99");
        BookingResource onLeave = new BookingResource();
        onLeave.setId(13L); onLeave.setTenantId(7L); onLeave.setName("Chen"); onLeave.setServiceIds("3");
        when(resourceRepo.findByTenantIdOrderByNameAsc(7L))
                .thenReturn(java.util.Arrays.asList(skilled, unskilled, onLeave));
        StaffShiftOverrideRepository shifts = mock(StaffShiftOverrideRepository.class);
        StaffShiftOverride leave = new StaffShiftOverride();
        leave.setTenantId(7L); leave.setResourceId(13L); leave.setShiftDate(monday); leave.setClosed(true);
        when(shifts.findByTenantIdAndShiftDateOrderByResourceIdAsc(7L, monday))
                .thenReturn(Collections.singletonList(leave));
        BookingCalendarService rosterCalendar = new BookingCalendarService(
                serviceRepo, resourceRepo, hoursRepo, blackoutRepo, busyRepo, bookingRepo,
                new BookingAvailabilityService(bookingRepo));
        rosterCalendar.setShiftOverrideRepo(shifts);
        BookingCalendarService.DurationPlan plan = rosterCalendar.durationPlan(tenant(true), "Facial");
        int capacity = rosterCalendar.capacityAt(tenant(true), monday, at(monday, 10, 0),
                at(monday, 10, 30), plan, null, null);
        assertEquals(1, capacity);
    }

    @Test
    public void flowModeDefaultsAutoAndTeamSettingIsPreserved() {
        Tenant tenant = tenant(true);
        assertEquals(BookingCalendarService.FLOW_AUTO, calendar.flowMode(tenant));
        assertTrue(calendar.autoBookIfAvailable(tenant));
        tenant.setBookingFlowMode(BookingCalendarService.FLOW_TEAM);
        assertFalse(calendar.autoBookIfAvailable(tenant));
        tenant.setBookingFlowMode(null);
        tenant.setBookingAutoConfirm(false);
        assertEquals(BookingCalendarService.FLOW_TEAM, calendar.flowMode(tenant));
    }

    @Test
    public void oldNullCapacityKeepsSingleSlotBehaviour() {
        stubHours();
        LocalDate monday = nextMonday();
        when(bookingRepo.findByTenantIdAndStatusInAndSlotStartGreaterThanEqualAndSlotStartLessThanOrderBySlotStartAsc(
                eq(7L), any(), any(), any()))
                .thenReturn(Collections.singletonList(bookingAt(monday, 10, BookingRequest.CONFIRMED, 9L)));
        assertFalse(calendar.availableSlots(tenant(true), monday, null, null).contains(at(monday, 10, 0)));
        assertTrue(calendar.availableSlots(tenant(true), monday, null, null).contains(at(monday, 10, 30)));
    }
}
