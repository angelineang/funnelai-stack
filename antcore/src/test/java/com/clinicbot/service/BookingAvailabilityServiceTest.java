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

    /** 2026-12-23 bug: "Wed 2026-12-27 2pm" became today Wed 12pm. */
    @Test
    public void explicitIsoDateBeatsWeekdayAndDateFragmentsAreNotTime() {
        LocalDate wed = LocalDate.of(2026, 12, 23);
        LocalDateTime hint = service.parseHint("Wed 2026-12-27", "2pm", wed);
        assertEquals(LocalDateTime.of(2026, 12, 27, 14, 0), hint);
        assertEquals(LocalDateTime.of(2026, 12, 27, 14, 0),
                service.parseHint("2026-12-27 2:00 PM", null, wed));
        BookingAvailabilityService.ParsedHint parsed =
                service.parseDetail("Wed 2026-12-27", "2pm", wed);
        assertTrue(parsed.explicitDate && parsed.explicitTime);
    }

    @Test
    public void explicitDateFormats() {
        LocalDate wed = LocalDate.of(2026, 12, 23);
        assertEquals(LocalDateTime.of(2026, 12, 27, 14, 0),
                service.parseHint("27 Dec 2026", "2pm", wed));
        assertEquals(LocalDateTime.of(2026, 12, 27, 14, 0),
                service.parseHint("Dec 27, 2026", "14:00", wed));
        assertEquals(LocalDateTime.of(2026, 12, 27, 14, 0),
                service.parseHint("27/12/2026", "2pm", wed));
        assertEquals(LocalDateTime.of(2026, 12, 27, 14, 0),
                service.parseHint("27 Disember 2026", "2 petang", wed));
        assertEquals(LocalDateTime.of(2026, 12, 27, 14, 0),
                service.parseHint("2026年12月27日", "下午2点".replace("点", ""), wed));
        assertEquals(LocalDateTime.of(2027, 1, 5, 10, 0),
                service.parseHint("5 Jan", "10am", wed));
    }

    @Test
    public void resolveSlotPreservesExplicitDateTimeExactly() {
        com.clinicbot.domain.Tenant tenant = new com.clinicbot.domain.Tenant();
        tenant.setId(1L);
        // 27 Dec 2026 is a Sunday (closed): must not slide to Wed/Mon noon.
        org.junit.jupiter.api.Assertions.assertNull(
                service.resolveSlot(tenant, "2026-12-27", "2pm"));
        // Monday 28 Dec 2026 2pm is preserved exactly (KL time).
        java.time.Instant slot = service.resolveSlot(tenant, "Mon 2026-12-28", "2pm");
        assertNotNull(slot);
        assertEquals(LocalDateTime.of(2026, 12, 28, 14, 0),
                slot.atZone(BookingAvailabilityService.ZONE).toLocalDateTime());
    }

    @Test
    public void formatsSlotInClinicZone() {
        LocalDateTime local = LocalDateTime.of(2026, 4, 16, 10, 0);
        String text = service.formatSlot(local.atZone(BookingAvailabilityService.ZONE).toInstant());
        assertTrue(text.contains("10:00"));
        assertTrue(text.toLowerCase().contains("thu") || text.contains("Thu"));
        // Full date always: weekday alone caused the Dec 23 vs 27 confusion.
        assertTrue(text.contains("16 Apr 2026"), text);
    }
}
