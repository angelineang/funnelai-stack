package com.clinicbot.service;

import java.time.Duration;
import java.time.Instant;

/** One reminder, sent once, during the 24 hours before a confirmed slot. */
public final class BookingReminderPlanner {

    public static final Duration LEAD = Duration.ofHours(24);

    private BookingReminderPlanner() {
    }

    public static boolean due(Instant now, Instant slotStart, Instant remindedAt) {
        if (now == null || slotStart == null || remindedAt != null) {
            return false;
        }
        if (!slotStart.isAfter(now)) {
            return false;
        }
        return !slotStart.isAfter(now.plus(LEAD));
    }

    public static boolean due(Instant now, Instant slotStart, Instant remindedAt, int leadHours) {
        if (now == null || slotStart == null || remindedAt != null || !slotStart.isAfter(now)) return false;
        return !slotStart.isAfter(now.plus(Duration.ofHours(Math.max(1, leadHours))));
    }

    public static String message(String template, String slotLabel) {
        String when = slotLabel == null ? "" : slotLabel;
        String line = template;
        if (line == null || line.trim().isEmpty() || "booking.reminder".equals(line)) {
            line = "Reminder: your appointment is {slot}. See you then.";
        }
        return line.replace("{slot}", when);
    }
}
