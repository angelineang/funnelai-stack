package com.clinicbot.service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Next free clinic slot from a spoken line such as "Saturday 11am".
 * Hours are 10:00–17:30, Monday–Saturday, Asia/Kuala_Lumpur. Sunday is closed.
 */
public final class PhoneSlots {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");
    static final LocalTime OPEN = LocalTime.of(10, 0);
    static final LocalTime LAST = LocalTime.of(17, 30);
    private static final DateTimeFormatter LABEL =
            DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);
    private static final Pattern CLOCK = Pattern.compile(
            "(?i)(?<![\\d])(\\d{1,2})(?::([0-5]\\d))?\\s*(am|pm)\\b");
    private static final Pattern CLOCK_24 = Pattern.compile(
            "(?<![\\d])([01]?\\d|2[0-3]):([0-5]\\d)(?!\\s*(?i:am|pm))");

    private PhoneSlots() {
    }

    public static final class Choice {
        public final Instant start;
        public final String label;
        /** True when the asked-for time was taken and a later free slot was used. */
        public final boolean moved;

        Choice(Instant start, String label, boolean moved) {
            this.start = start;
            this.label = label;
            this.moved = moved;
        }
    }

    /** Null when the line has neither a day nor a time. */
    public static Choice pick(String text, LocalDateTime now, Set<Instant> taken) {
        if (text == null || now == null) {
            return null;
        }
        String t = text.toLowerCase(Locale.ROOT);
        DayOfWeek wantDay = weekday(t);
        LocalTime wantTime = clock(text);
        if (wantDay == null && wantTime == null) {
            return null;
        }
        List<LocalDateTime> open = openSlots(now);
        LocalDateTime exact = null;
        for (LocalDateTime slot : open) {
            if (matches(slot, wantDay, wantTime)) {
                exact = slot;
                break;
            }
        }
        if (exact == null) {
            return null;
        }
        if (!isTaken(exact, taken)) {
            return choice(exact, false);
        }
        for (LocalDateTime slot : open) {
            if (!slot.isBefore(exact) && !isTaken(slot, taken)) {
                return choice(slot, true);
            }
        }
        return null;
    }

    public static String reply(Choice choice) {
        if (choice == null) {
            return "I didn't catch a day and time. Try Saturday 11am.";
        }
        if (choice.moved) {
            return "That time is taken. Booked " + choice.label + " instead.";
        }
        return choice.label + " is free. Booked.";
    }

    private static Choice choice(LocalDateTime when, boolean moved) {
        return new Choice(when.atZone(ZONE).toInstant(), LABEL.format(when), moved);
    }

    private static boolean isTaken(LocalDateTime when, Set<Instant> taken) {
        if (taken == null || taken.isEmpty()) {
            return false;
        }
        return taken.contains(when.atZone(ZONE).toInstant());
    }

    private static boolean matches(LocalDateTime slot, DayOfWeek wantDay, LocalTime wantTime) {
        if (wantDay != null && slot.getDayOfWeek() != wantDay) {
            return false;
        }
        return wantTime == null || slot.toLocalTime().equals(wantTime);
    }

    private static List<LocalDateTime> openSlots(LocalDateTime now) {
        List<LocalDateTime> out = new ArrayList<LocalDateTime>();
        LocalDate start = now.toLocalDate();
        for (int day = 0; day < 21; day++) {
            LocalDate date = start.plusDays(day);
            if (date.getDayOfWeek() == DayOfWeek.SUNDAY) {
                continue;
            }
            for (LocalTime time = OPEN; !time.isAfter(LAST); time = time.plusMinutes(30)) {
                LocalDateTime when = LocalDateTime.of(date, time);
                if (when.isAfter(now)) {
                    out.add(when);
                }
            }
        }
        return out;
    }

    static DayOfWeek weekday(String lower) {
        if (contains(lower, "monday", "mon", "isnin", "周一", "星期一")) {
            return DayOfWeek.MONDAY;
        }
        if (contains(lower, "tuesday", "tue", "selasa", "周二", "星期二")) {
            return DayOfWeek.TUESDAY;
        }
        if (contains(lower, "wednesday", "wed", "rabu", "周三", "星期三")) {
            return DayOfWeek.WEDNESDAY;
        }
        if (contains(lower, "thursday", "thu", "khamis", "周四", "星期四")) {
            return DayOfWeek.THURSDAY;
        }
        if (contains(lower, "friday", "fri", "jumaat", "周五", "星期五")) {
            return DayOfWeek.FRIDAY;
        }
        if (contains(lower, "saturday", "sat", "sabtu", "周六", "星期六")) {
            return DayOfWeek.SATURDAY;
        }
        if (contains(lower, "sunday", "sun", "ahad", "周日", "星期日")) {
            return DayOfWeek.SUNDAY;
        }
        return null;
    }

    static LocalTime clock(String text) {
        Matcher ampm = CLOCK.matcher(text);
        if (ampm.find()) {
            int hour = Integer.parseInt(ampm.group(1));
            int minute = ampm.group(2) == null ? 0 : Integer.parseInt(ampm.group(2));
            String suffix = ampm.group(3).toLowerCase(Locale.ROOT);
            if (hour < 1 || hour > 12 || minute > 59) {
                return null;
            }
            if ("pm".equals(suffix) && hour < 12) {
                hour += 12;
            }
            if ("am".equals(suffix) && hour == 12) {
                hour = 0;
            }
            return snap(LocalTime.of(hour, minute));
        }
        Matcher h24 = CLOCK_24.matcher(text);
        if (h24.find()) {
            return snap(LocalTime.of(Integer.parseInt(h24.group(1)), Integer.parseInt(h24.group(2))));
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (contains(lower, "morning", "pagi", "早上")) {
            return OPEN;
        }
        if (contains(lower, "afternoon", "petang", "下午")) {
            return LocalTime.of(14, 0);
        }
        if (contains(lower, "evening", "malam", "晚上")) {
            return LocalTime.of(17, 0);
        }
        return null;
    }

    /** Move a spoken time onto the 30-minute grid, inside open hours. */
    private static LocalTime snap(LocalTime time) {
        int minute = time.getMinute() < 15 ? 0 : time.getMinute() < 45 ? 30 : 0;
        int hour = time.getMinute() >= 45 ? time.getHour() + 1 : time.getHour();
        if (hour >= 24) {
            return null;
        }
        LocalTime snapped = LocalTime.of(hour, minute);
        if (snapped.isBefore(OPEN) || snapped.isAfter(LAST)) {
            return null;
        }
        return snapped;
    }

    private static boolean contains(String text, String... words) {
        for (String word : words) {
            if (text.contains(word)) {
                return true;
            }
        }
        return false;
    }
}
