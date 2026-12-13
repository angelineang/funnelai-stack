package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class WeekdayCommandTest {

    @Test
    void mondayToWednesdayKeepsFifteenSeconds() {
        WeekdayCommand command = WeekdayCommand.parse("15s video and post Monday to Wednesday");
        assertEquals(15, command.seconds);
        assertEquals(3, command.days.size());
        assertEquals(DayOfWeek.MONDAY, command.days.get(0));
        assertEquals(DayOfWeek.WEDNESDAY, command.days.get(2));
    }

    @Test
    void missingDaysDefaultToMidweek() {
        WeekdayCommand command = WeekdayCommand.parse("make a video and schedule the posts");
        assertEquals(15, command.seconds);
        assertEquals(DayOfWeek.MONDAY, command.days.get(0));
        assertEquals(DayOfWeek.TUESDAY, command.days.get(1));
        assertEquals(DayOfWeek.WEDNESDAY, command.days.get(2));
    }

    @Test
    void secondsOutsideFourToSixtyStayFifteen() {
        WeekdayCommand command = WeekdayCommand.parse("2s video and post Friday");
        assertEquals(15, command.seconds);
        assertEquals(1, command.days.size());
        assertEquals(DayOfWeek.FRIDAY, command.days.get(0));
    }

    @Test
    void nextTenAmIsStillAhead() {
        LocalDateTime wednesdayMorning = LocalDateTime.of(2026, 12, 16, 9, 0);
        WeekdayCommand command = WeekdayCommand.parse("post a video on Wednesday");
        List<Instant> times = WeekdayCommand.scheduleAt(command.days, wednesdayMorning, 10);
        assertEquals(1, times.size());
        LocalDateTime when = LocalDateTime.ofInstant(times.get(0), ZoneId.of("Asia/Kuala_Lumpur"));
        assertEquals(16, when.getDayOfMonth());
        assertEquals(10, when.getHour());
        assertTrue(when.isAfter(wednesdayMorning));
    }

    @Test
    void blankLineIsRejected() {
        try {
            WeekdayCommand.parse("  ");
            fail("empty text should be rejected");
        } catch (IllegalArgumentException ex) {
            assertTrue(ex.getMessage().contains("Monday to Wednesday"));
        }
    }
}
