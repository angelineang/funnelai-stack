package com.clinicbot.service;

import com.clinicbot.repository.BookingRequestRepository;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

public class BookingAvailabilityServiceTest {

    private final BookingAvailabilityService service =
            new BookingAvailabilityService(mock(BookingRequestRepository.class));

    @Test
    public void parsesThursdayMorning() {
        LocalDate friday = LocalDate.of(2026, 4, 10); // Friday
        LocalDateTime hint = service.parseHint("Thursday morning", null, friday);
        assertNotNull(hint);
        assertEquals(DayOfWeek.THURSDAY, hint.getDayOfWeek());
        assertEquals(LocalTime.of(10, 0), hint.toLocalTime());
        assertTrue(hint.toLocalDate().isAfter(friday) || hint.toLocalDate().equals(friday));
    }

    @Test
    public void parsesExplicitTime() {
        LocalDate today = LocalDate.of(2026, 4, 11);
        LocalDateTime hint = service.parseHint("Saturday", "11:00 AM", today);
        assertNotNull(hint);
        assertEquals(DayOfWeek.SATURDAY, hint.getDayOfWeek());
        assertEquals(LocalTime.of(11, 0), hint.toLocalTime());
    }

    @Test
    public void formatsSlotInClinicZone() {
        LocalDateTime local = LocalDateTime.of(2026, 4, 16, 10, 0);
        String text = service.formatSlot(local.atZone(BookingAvailabilityService.ZONE).toInstant());
        assertTrue(text.contains("10:00"));
        assertTrue(text.toLowerCase().contains("thu") || text.contains("Thu"));
    }
}
