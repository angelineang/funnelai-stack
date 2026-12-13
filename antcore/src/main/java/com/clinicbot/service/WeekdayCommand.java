package com.clinicbot.service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One line such as "15s video and post Monday to Wednesday"
 * becomes a video prompt plus the next Mon, Tue and Wed post times.
 */
public final class WeekdayCommand {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");
    private static final Pattern SECONDS = Pattern.compile("(?i)(\\d{1,2})\\s*(?:s|sec|secs|seconds?)\\b");
    private static final DayOfWeek[] WEEK = {
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY
    };

    public final List<DayOfWeek> days;
    public final int seconds;
    public final String caption;

    private WeekdayCommand(List<DayOfWeek> days, int seconds, String caption) {
        this.days = days;
        this.seconds = seconds;
        this.caption = caption;
    }

    public static WeekdayCommand parse(String text) {
        String raw = text == null ? "" : text.trim();
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("Say the video and the days, for example: 15s video and post Monday to Wednesday.");
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        if (!intent(lower)) {
            throw new IllegalArgumentException("Say the video and the days, for example: 15s video and post Monday to Wednesday.");
        }
        List<DayOfWeek> days = days(lower);
        if (days.isEmpty()) {
            days = new ArrayList<DayOfWeek>();
            days.add(DayOfWeek.MONDAY);
            days.add(DayOfWeek.TUESDAY);
            days.add(DayOfWeek.WEDNESDAY);
        }
        int seconds = 15;
        Matcher matcher = SECONDS.matcher(raw);
        if (matcher.find()) {
            int parsed = Integer.parseInt(matcher.group(1));
            if (parsed >= 4 && parsed <= 60) {
                seconds = parsed;
            }
        }
        String caption = raw.length() > 240 ? raw.substring(0, 240).trim() : raw;
        return new WeekdayCommand(days, seconds, caption);
    }

    /** Next future occurrence of each day at {@code hour}, in Asia/Kuala_Lumpur. */
    public static List<Instant> scheduleAt(List<DayOfWeek> days, LocalDateTime now, int hour) {
        int useHour = hour < 0 || hour > 23 ? 10 : hour;
        List<Instant> out = new ArrayList<Instant>();
        if (days == null || now == null) {
            return out;
        }
        for (DayOfWeek day : days) {
            int add = (day.getValue() - now.getDayOfWeek().getValue() + 7) % 7;
            LocalDate date = now.toLocalDate().plusDays(add);
            LocalDateTime when = date.atTime(useHour, 0);
            if (!when.isAfter(now)) {
                when = when.plusWeeks(1);
            }
            out.add(when.atZone(ZONE).toInstant());
        }
        return out;
    }

    private static boolean intent(String lower) {
        return lower.contains("video") || lower.contains("clip") || lower.contains("post")
                || lower.contains("schedule") || lower.contains("视频") || lower.contains("发")
                || lower.contains("pos") || lower.contains("jadual");
    }

    private static List<DayOfWeek> days(String lower) {
        if (range(lower)) {
            List<DayOfWeek> midweek = new ArrayList<DayOfWeek>();
            midweek.add(DayOfWeek.MONDAY);
            midweek.add(DayOfWeek.TUESDAY);
            midweek.add(DayOfWeek.WEDNESDAY);
            return midweek;
        }
        Set<DayOfWeek> found = new LinkedHashSet<DayOfWeek>();
        addIf(found, lower, DayOfWeek.MONDAY, "monday", "\\bmon\\b", "isnin", "周一", "星期一");
        addIf(found, lower, DayOfWeek.TUESDAY, "tuesday", "\\btue\\b", "selasa", "周二", "星期二");
        addIf(found, lower, DayOfWeek.WEDNESDAY, "wednesday", "\\bwed\\b", "rabu", "周三", "星期三");
        addIf(found, lower, DayOfWeek.THURSDAY, "thursday", "\\bthu\\b", "khamis", "周四", "星期四");
        addIf(found, lower, DayOfWeek.FRIDAY, "friday", "\\bfri\\b", "jumaat", "周五", "星期五");
        addIf(found, lower, DayOfWeek.SATURDAY, "saturday", "\\bsat\\b", "sabtu", "周六", "星期六");
        addIf(found, lower, DayOfWeek.SUNDAY, "sunday", "\\bsun\\b", "ahad", "周日", "星期日");
        List<DayOfWeek> ordered = new ArrayList<DayOfWeek>();
        for (DayOfWeek day : WEEK) {
            if (found.contains(day)) {
                ordered.add(day);
            }
        }
        return ordered;
    }

    private static boolean range(String lower) {
        return lower.contains("mon-wed") || lower.contains("mon–wed") || lower.contains("monday to wednesday")
                || lower.contains("monday-wednesday") || lower.contains("mon to wed")
                || lower.contains("isnin hingga rabu") || lower.contains("isnin sampai rabu")
                || lower.contains("isnin-rabu")
                || lower.contains("周一到周三") || lower.contains("周一至周三")
                || lower.contains("星期一到星期三");
    }

    private static void addIf(Set<DayOfWeek> found, String lower, DayOfWeek day, String... tokens) {
        for (String token : tokens) {
            if (token.startsWith("\\b")) {
                if (Pattern.compile(token).matcher(lower).find()) {
                    found.add(day);
                    return;
                }
            } else if (lower.contains(token)) {
                found.add(day);
                return;
            }
        }
    }
}
