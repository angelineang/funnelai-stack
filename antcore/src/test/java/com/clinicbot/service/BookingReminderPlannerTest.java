package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BookingReminderPlannerTest {

    private final Instant now = Instant.parse("2026-12-14T02:00:00Z");

    @Test
    void dueOnlyInsideTheDayBeforeTheSlot() {
        assertTrue(BookingReminderPlanner.due(now, now.plus(Duration.ofHours(24)), null));
        assertTrue(BookingReminderPlanner.due(now, now.plus(Duration.ofMinutes(30)), null));
        assertFalse(BookingReminderPlanner.due(now, now.plus(Duration.ofHours(25)), null));
        assertFalse(BookingReminderPlanner.due(now, now, null));
        assertFalse(BookingReminderPlanner.due(now, now.minus(Duration.ofMinutes(1)), null));
        assertFalse(BookingReminderPlanner.due(now, now.plus(Duration.ofHours(2)), now));
        assertFalse(BookingReminderPlanner.due(now, null, null));
    }

    @Test
    void messageNamesTheSlot() {
        assertEquals("Reminder: your appointment is Thu, 10:00 AM. See you then.",
                BookingReminderPlanner.message(
                        "Reminder: your appointment is {slot}. See you then.", "Thu, 10:00 AM"));
        assertEquals("Reminder: your appointment is Thu, 10:00 AM. See you then.",
                BookingReminderPlanner.message("booking.reminder", "Thu, 10:00 AM"));
    }
}
