package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Internal clinic slot calendar. Resolves preferred day/time text into a free slot
 * and marks bookings confirmed when auto-confirm is on.
 */
@Service
public class BookingAvailabilityService {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");
    public static final int SLOT_MINUTES = 30;
    public static final LocalTime OPEN = LocalTime.of(10, 0);
    public static final LocalTime CLOSE = LocalTime.of(18, 0);
    /** Customers cannot book a slot starting within this many hours from now. */
    public static final long MIN_LEAD_HOURS = 2;
    /** Waiting requests auto-expire once their time is this far in the past. */
    public static final long EXPIRE_AFTER_HOURS = 1;

    public Instant earliestBookable(Instant now) {
        return (now == null ? Instant.now() : now).plusSeconds(MIN_LEAD_HOURS * 3600L);
    }

    public boolean isTooSoon(Instant slotStart, Instant now) {
        return slotStart != null && slotStart.isBefore(earliestBookable(now));
    }

    /** Explicit preferred date+time as an instant, or null when not fully stated. */
    public Instant preferredInstant(String preferredDate, String preferredTime) {
        ParsedHint p = parseDetail(preferredDate, preferredTime, LocalDate.now(ZONE));
        if (p == null || !p.explicitTime) return null;
        return p.dateTime.atZone(ZONE).toInstant();
    }

    /** True when the stated preference starts within the 2h lead window (or past). */
    public boolean preferenceTooSoon(String preferredDate, String preferredTime, Instant now) {
        Instant at = preferredInstant(preferredDate, preferredTime);
        if (at != null) return isTooSoon(at, now);
        ParsedHint p = parseDetail(preferredDate, preferredTime, LocalDate.now(ZONE));
        // Date stated as today/past with no time: no bookable time can be
        // assumed; customer must pick a time at least 2h ahead.
        return p != null && p.dateMentioned && !p.dateTime.toLocalDate().isAfter(LocalDate.now(ZONE));
    }

    private static final Pattern TIME_PATTERN = Pattern.compile(
            "(?i)\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b");
    private static final DateTimeFormatter DISPLAY =
            DateTimeFormatter.ofPattern("EEE, d MMM yyyy, h:mm a", Locale.ENGLISH);

    private final BookingRequestRepository bookingRequestRepository;

    public BookingAvailabilityService(BookingRequestRepository bookingRequestRepository) {
        this.bookingRequestRepository = bookingRequestRepository;
    }

    /** True unless the tenant explicitly disabled auto-confirm. */
    public boolean autoConfirmEnabled(Tenant tenant) {
        return tenant == null || tenant.isBookingAutoConfirm();
    }

    /**
     * Picks the next free slot matching preferred day/time text.
     * Returns null when nothing free is found in the next 14 days.
     */
    public Instant resolveSlot(Tenant tenant, String preferredDate, String preferredTime) {
        ParsedHint parsed = parseDetail(preferredDate, preferredTime, LocalDate.now(ZONE));
        LocalDateTime hint = parsed == null ? null : parsed.dateTime;
        // Customer named an exact date (and time): preserve it. Never slide
        // to today / another day / another hour — return null when that exact
        // slot is closed, taken or past so the team reschedules explicitly.
        if (parsed != null && parsed.explicitDate) {
            if (parsed.explicitTime) {
                Instant exact = hint.atZone(ZONE).toInstant();
                if (isTooSoon(exact, Instant.now()) || !isOpenDay(hint.toLocalDate())
                        || hint.toLocalTime().isBefore(OPEN)
                        || hint.toLocalTime().plusMinutes(SLOT_MINUTES).isAfter(CLOSE)
                        || slotTaken(tenant.getId(), exact, null)) {
                    return null;
                }
                return exact;
            }
            if (hint.toLocalDate().isBefore(LocalDate.now(ZONE))) {
                return null;
            }
        }
        LocalDate startDay = hint != null ? hint.toLocalDate() : LocalDate.now(ZONE);
        LocalTime preferTime = hint != null ? hint.toLocalTime() : null;
        if (preferTime != null && preferTime.equals(LocalTime.MIDNIGHT) && hint != null
                && hint.getHour() == 0 && hint.getMinute() == 0
                && !looksLikeExplicitTime(preferredDate, preferredTime)) {
            preferTime = null;
        }

        Long tenantId = tenant.getId();
        Long excludeId = null;
        int maxDays = parsed != null && parsed.explicitDate ? 1 : 14;
        for (int day = 0; day < maxDays; day++) {
            LocalDate date = startDay.plusDays(day);
            if (!isOpenDay(date)) {
                continue;
            }
            List<LocalTime> candidates = slotStarts(date);
            for (LocalTime t : candidates) {
                if (preferTime != null && day == 0 && t.isBefore(preferTime)) {
                    continue;
                }
                if (isTooSoon(LocalDateTime.of(date, t).atZone(ZONE).toInstant(), Instant.now())) {
                    continue;
                }
                Instant start = LocalDateTime.of(date, t).atZone(ZONE).toInstant();
                if (!slotTaken(tenantId, start, excludeId)) {
                    return start;
                }
            }
            // After first day, ignore the preferred clock time so later days still fill.
            preferTime = null;
        }
        return null;
    }

    public String formatSlot(Instant slotStart) {
        if (slotStart == null) {
            return "";
        }
        return DISPLAY.format(slotStart.atZone(ZONE));
    }

    public boolean slotTaken(Long tenantId, Instant slotStart, Long excludeBookingId) {
        if (tenantId == null || slotStart == null) {
            return true;
        }
        Instant end = slotStart.plusSeconds(SLOT_MINUTES * 60L);
        List<BookingRequest> held = bookingRequestRepository
                .findByTenantIdAndStatusAndSlotStartGreaterThanEqualAndSlotStartLessThan(
                        tenantId, BookingRequest.CONFIRMED,
                        slotStart.minusSeconds(SLOT_MINUTES * 60L), end);
        for (BookingRequest b : held) {
            if (excludeBookingId != null && excludeBookingId.equals(b.getId())) {
                continue;
            }
            Instant other = b.getSlotStart();
            if (other == null) {
                continue;
            }
            Instant otherEnd = other.plusSeconds(SLOT_MINUTES * 60L);
            if (other.isBefore(end) && slotStart.isBefore(otherEnd)) {
                return true;
            }
        }
        return false;
    }

    private boolean isOpenDay(LocalDate date) {
        DayOfWeek d = date.getDayOfWeek();
        return d != DayOfWeek.SUNDAY;
    }

    private List<LocalTime> slotStarts(LocalDate date) {
        List<LocalTime> out = new ArrayList<LocalTime>();
        LocalTime t = OPEN;
        while (t.plusMinutes(SLOT_MINUTES).compareTo(CLOSE) <= 0) {
            out.add(t);
            t = t.plusMinutes(SLOT_MINUTES);
        }
        return out;
    }

    private boolean looksLikeExplicitTime(String preferredDate, String preferredTime) {
        String blob = join(preferredDate, preferredTime).toLowerCase(Locale.ROOT);
        return TIME_PATTERN.matcher(blob).find()
                || blob.contains("morning")
                || blob.contains("afternoon")
                || blob.contains("evening")
                || blob.contains("pagi")
                || blob.contains("petang")
                || blob.contains("malam");
    }

    LocalDateTime parseHint(String preferredDate, String preferredTime, LocalDate today) {
        ParsedHint parsed = parseDetail(preferredDate, preferredTime, today);
        return parsed == null ? null : parsed.dateTime;
    }

    /** Parsed preference plus whether the customer named an exact date/time. */
    public static class ParsedHint {
        public final LocalDateTime dateTime;
        public final boolean explicitDate;
        public final boolean explicitTime;
        public final boolean dateMentioned;

        ParsedHint(LocalDateTime dateTime, boolean explicitDate, boolean explicitTime) {
            this(dateTime, explicitDate, explicitTime, explicitDate);
        }

        ParsedHint(LocalDateTime dateTime, boolean explicitDate, boolean explicitTime,
                   boolean dateMentioned) {
            this.dateTime = dateTime;
            this.explicitDate = explicitDate;
            this.explicitTime = explicitTime;
            this.dateMentioned = dateMentioned;
        }
    }

    /**
     * Explicit calendar dates win over weekday words and today/tomorrow:
     * "Wed 2026-12-27 2pm" is 27 Dec 2026 14:00, not today (Wed) at noon —
     * the old parser read the "12" in 2026-12-27 as 12pm and the weekday as
     * today. Date fragments are stripped before time matching for the same
     * reason. Supports ISO, d/m/Y, d-m-Y, "27 Dec 2026", "Dec 27", BM month
     * names and Chinese 12月27日.
     */
    public ParsedHint parseDetail(String preferredDate, String preferredTime, LocalDate today) {
        String blob = join(preferredDate, preferredTime).trim().toLowerCase(Locale.ROOT);
        if (blob.isEmpty()) {
            return null;
        }

        ExplicitDate explicit = explicitDate(blob, today);
        boolean dateMentioned = explicit != null || blob.contains("tomorrow")
                || blob.contains("esok") || blob.contains("明天") || blob.contains("today")
                || blob.contains("hari ini") || blob.contains("今天")
                || namedWeekday(blob, today) != null;
        LocalDate day;
        if (explicit != null) {
            day = explicit.date;
        } else if (blob.contains("tomorrow") || blob.contains("esok") || blob.contains("明天")) {
            day = today.plusDays(1);
        } else if (blob.contains("today") || blob.contains("hari ini") || blob.contains("今天")) {
            day = today;
        } else {
            LocalDate named = namedWeekday(blob, today);
            day = named != null ? named : today;
        }

        String timeBlob = explicit == null ? blob
                : (blob.substring(0, explicit.start) + " " + blob.substring(explicit.end)).trim();
        LocalTime time = null;
        boolean explicitTime = false;
        if (timeBlob.contains("morning") || timeBlob.contains("pagi") || timeBlob.contains("早上")) {
            time = LocalTime.of(10, 0);
        } else if (timeBlob.contains("afternoon") || timeBlob.contains("petang") || timeBlob.contains("下午")) {
            time = LocalTime.of(14, 0);
        } else if (timeBlob.contains("evening") || timeBlob.contains("malam")
                || timeBlob.contains("night") || timeBlob.contains("晚上")) {
            time = LocalTime.of(17, 0);
        }

        Matcher m = TIME_PATTERN.matcher(timeBlob);
        if (m.find()) {
            int hour = Integer.parseInt(m.group(1));
            int minute = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
            String ampm = m.group(3);
            if (ampm != null) {
                if ("pm".equalsIgnoreCase(ampm) && hour < 12) {
                    hour += 12;
                }
                if ("am".equalsIgnoreCase(ampm) && hour == 12) {
                    hour = 0;
                }
            } else if (hour < 8) {
                // Clinic-style: "2" without am/pm → 14:00
                hour += 12;
            }
            if (hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59) {
                time = LocalTime.of(hour, minute);
                explicitTime = true;
            }
        }

        if (time == null) {
            time = LocalTime.MIDNIGHT;
        }
        return new ParsedHint(LocalDateTime.of(day, time), explicit != null, explicitTime, dateMentioned);
    }

    private static class ExplicitDate {
        final LocalDate date;
        final int start;
        final int end;

        ExplicitDate(LocalDate date, int start, int end) {
            this.date = date;
            this.start = start;
            this.end = end;
        }
    }

    private static final String[] MONTH_NAMES = {
            "january|januari|jan", "february|februari|feb", "march|mac|mar",
            "april|apr", "may|mei", "june|jun", "july|julai|jul",
            "august|ogos|aug", "september|sep", "october|oktober|oct",
            "november|nov", "december|disember|dec"
    };

    private ExplicitDate explicitDate(String blob, LocalDate today) {
        // ISO: 2026-12-27
        Matcher iso = Pattern.compile("\\b(20\\d{2})-(\\d{1,2})-(\\d{1,2})\\b").matcher(blob);
        if (iso.find()) {
            LocalDate date = safeDate(num(iso, 1), num(iso, 2), num(iso, 3));
            if (date != null) return new ExplicitDate(date, iso.start(), iso.end());
        }
        // Chinese: 2026年12月27日 / 12月27日
        Matcher zh = Pattern.compile("(?:(20\\d{2})\\s*年\\s*)?(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*[日号]?")
                .matcher(blob);
        if (zh.find()) {
            int year = zh.group(1) == null ? today.getYear() : num(zh, 1);
            LocalDate date = safeDate(year, num(zh, 2), num(zh, 3));
            if (date != null) {
                return new ExplicitDate(rollForward(date, zh.group(1) != null, today),
                        zh.start(), zh.end());
            }
        }
        // Numeric d/m/Y, d-m-Y, d.m.Y (Malaysian order), year optional.
        Matcher numeric = Pattern.compile(
                "\\b(\\d{1,2})[/\\-.](\\d{1,2})(?:[/\\-.](20\\d{2}|\\d{2}))?\\b").matcher(blob);
        if (numeric.find()) {
            int year = numeric.group(3) == null ? today.getYear() : num(numeric, 3);
            if (year < 100) year += 2000;
            LocalDate date = safeDate(year, num(numeric, 2), num(numeric, 1));
            if (date != null) {
                return new ExplicitDate(rollForward(date, numeric.group(3) != null, today),
                        numeric.start(), numeric.end());
            }
        }
        // Month names: "27 dec 2026", "dec 27, 2026", "27 december", "disember 27"
        for (int month = 1; month <= 12; month++) {
            String names = MONTH_NAMES[month - 1];
            Matcher dayFirst = Pattern.compile(
                    "\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:" + names + ")\\b\\s*,?\\s*(20\\d{2})?")
                    .matcher(blob);
            if (dayFirst.find()) {
                int year = dayFirst.group(2) == null ? today.getYear() : num(dayFirst, 2);
                LocalDate date = safeDate(year, month, num(dayFirst, 1));
                if (date != null) {
                    return new ExplicitDate(rollForward(date, dayFirst.group(2) != null, today),
                            dayFirst.start(), dayFirst.end());
                }
            }
            Matcher monthFirst = Pattern.compile(
                    "\\b(?:" + names + ")\\b\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b\\s*,?\\s*(20\\d{2})?")
                    .matcher(blob);
            if (monthFirst.find()) {
                int year = monthFirst.group(2) == null ? today.getYear() : num(monthFirst, 2);
                LocalDate date = safeDate(year, month, num(monthFirst, 1));
                if (date != null) {
                    return new ExplicitDate(rollForward(date, monthFirst.group(2) != null, today),
                            monthFirst.start(), monthFirst.end());
                }
            }
        }
        // Ordinal day only: "on the 27th" → that day this month, else next.
        Matcher ordinal = Pattern.compile("\\b(\\d{1,2})(?:st|nd|rd|th)\\b").matcher(blob);
        if (ordinal.find()) {
            LocalDate date = safeDate(today.getYear(), today.getMonthValue(), num(ordinal, 1));
            if (date != null) {
                if (date.isBefore(today)) date = date.plusMonths(1);
                return new ExplicitDate(date, ordinal.start(), ordinal.end());
            }
        }
        return null;
    }

    /** No-year dates already past mean next year (booking in Dec for Jan). */
    private static LocalDate rollForward(LocalDate date, boolean yearGiven, LocalDate today) {
        return !yearGiven && date.isBefore(today.minusDays(1)) ? date.plusYears(1) : date;
    }

    private static int num(Matcher matcher, int group) {
        return Integer.parseInt(matcher.group(group));
    }

    private static LocalDate safeDate(int year, int month, int day) {
        try {
            return LocalDate.of(year, month, day);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private LocalDate namedWeekday(String blob, LocalDate today) {
        DayOfWeek dow = null;
        for (DayOfWeek candidate : DayOfWeek.values()) {
            String full = candidate.getDisplayName(TextStyle.FULL, Locale.ENGLISH).toLowerCase(Locale.ROOT);
            String abbr = candidate.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).toLowerCase(Locale.ROOT);
            if (blob.contains(full) || blob.matches(".*\\b" + Pattern.quote(abbr) + "\\b.*")) {
                dow = candidate;
                break;
            }
        }
        if (dow == null) {
            String[][] ms = {
                    {"isnin", "MONDAY"}, {"selasa", "TUESDAY"}, {"rabu", "WEDNESDAY"},
                    {"khamis", "THURSDAY"}, {"jumaat", "FRIDAY"}, {"sabtu", "SATURDAY"},
                    {"ahad", "SUNDAY"}
            };
            for (String[] pair : ms) {
                if (blob.contains(pair[0])) {
                    dow = DayOfWeek.valueOf(pair[1]);
                    break;
                }
            }
        }
        if (dow == null) {
            return null;
        }
        boolean wantNext = blob.contains("next");
        LocalDate d = today;
        for (int i = 0; i < 15; i++) {
            if (d.getDayOfWeek() == dow) {
                if (wantNext && i == 0) {
                    d = d.plusDays(1);
                    continue;
                }
                return d;
            }
            d = d.plusDays(1);
        }
        return null;
    }

    private static String join(String a, String b) {
        StringBuilder sb = new StringBuilder();
        if (a != null && !a.trim().isEmpty()) {
            sb.append(a.trim());
        }
        if (b != null && !b.trim().isEmpty()) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(b.trim());
        }
        return sb.toString();
    }
}
