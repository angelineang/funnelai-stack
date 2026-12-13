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

    private static final Pattern TIME_PATTERN = Pattern.compile(
            "(?i)\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b");
    private static final DateTimeFormatter DISPLAY =
            DateTimeFormatter.ofPattern("EEE, h:mm a", Locale.ENGLISH);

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
        LocalDateTime hint = parseHint(preferredDate, preferredTime, LocalDate.now(ZONE));
        LocalDate startDay = hint != null ? hint.toLocalDate() : LocalDate.now(ZONE);
        LocalTime preferTime = hint != null ? hint.toLocalTime() : null;
        if (preferTime != null && preferTime.equals(LocalTime.MIDNIGHT) && hint != null
                && hint.getHour() == 0 && hint.getMinute() == 0
                && !looksLikeExplicitTime(preferredDate, preferredTime)) {
            preferTime = null;
        }

        Long tenantId = tenant.getId();
        Long excludeId = null;
        for (int day = 0; day < 14; day++) {
            LocalDate date = startDay.plusDays(day);
            if (!isOpenDay(date)) {
                continue;
            }
            List<LocalTime> candidates = slotStarts(date);
            for (LocalTime t : candidates) {
                if (preferTime != null && day == 0 && t.isBefore(preferTime)) {
                    continue;
                }
                if (day == 0 && preferTime == null && date.equals(LocalDate.now(ZONE))
                        && LocalDateTime.of(date, t).isBefore(LocalDateTime.now(ZONE))) {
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
        String blob = join(preferredDate, preferredTime).trim().toLowerCase(Locale.ROOT);
        if (blob.isEmpty()) {
            return null;
        }

        LocalDate day = today;
        if (blob.contains("tomorrow") || blob.contains("esok")) {
            day = today.plusDays(1);
        } else if (blob.contains("today") || blob.contains("hari ini")) {
            day = today;
        } else {
            LocalDate named = namedWeekday(blob, today);
            if (named != null) {
                day = named;
            }
        }

        LocalTime time = null;
        if (blob.contains("morning") || blob.contains("pagi")) {
            time = LocalTime.of(10, 0);
        } else if (blob.contains("afternoon") || blob.contains("petang")) {
            time = LocalTime.of(14, 0);
        } else if (blob.contains("evening") || blob.contains("malam") || blob.contains("night")) {
            time = LocalTime.of(17, 0);
        }

        Matcher m = TIME_PATTERN.matcher(blob);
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
            }
        }

        if (time == null) {
            time = LocalTime.MIDNIGHT;
        }
        return LocalDateTime.of(day, time);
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
