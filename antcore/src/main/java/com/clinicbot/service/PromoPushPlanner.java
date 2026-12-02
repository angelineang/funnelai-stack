package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PromoScheduleMode;
import com.clinicbot.domain.Promotion;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Decides whether a verified promotion should go to one lead.
 * Keyword match is case-insensitive word overlap. No model call.
 */
public final class PromoPushPlanner {

    private static final Set<String> STOP = new HashSet<String>(Arrays.asList(
            "the", "and", "for", "with", "from", "this", "that", "your", "you", "our",
            "can", "help", "not", "but", "are", "was", "dan", "untuk", "yang", "ini",
            "anda", "kami", "dengan", "atau", "pada", "ada", "tidak"));

    private PromoPushPlanner() {
    }

    /** Calendar day is a send day, and this lead has not already been sent in the period. */
    public static boolean calendarDue(PromoScheduleMode mode, Integer dayOfMonth, Integer intervalDays,
                                      LocalDate runOn, LocalDate today, Instant lastSentAt) {
        if (mode == null || today == null || mode == PromoScheduleMode.INTEREST) {
            return false;
        }
        if (alreadySentThisPeriod(mode, intervalDays, today, lastSentAt)) {
            return false;
        }
        if (mode == PromoScheduleMode.MONTHLY) {
            return dayMatches(dayOfMonth, today);
        }
        if (mode == PromoScheduleMode.EVERY_N_DAYS) {
            return intervalDays != null && intervalDays.intValue() >= 1;
        }
        if (mode == PromoScheduleMode.ONCE) {
            return runOn != null && today.equals(runOn);
        }
        return false;
    }

    /** True when lastSentAt falls inside the current schedule period. Interest and once: any earlier send. */
    public static boolean alreadySentThisPeriod(PromoScheduleMode mode, Integer intervalDays,
                                                LocalDate today, Instant lastSentAt) {
        if (lastSentAt == null || today == null || mode == null) {
            return false;
        }
        LocalDate sentOn = lastSentAt.atZone(ZoneId.systemDefault()).toLocalDate();
        if (mode == PromoScheduleMode.MONTHLY) {
            return sentOn.getYear() == today.getYear() && sentOn.getMonthValue() == today.getMonthValue();
        }
        if (mode == PromoScheduleMode.EVERY_N_DAYS) {
            int n = intervalDays == null ? 1 : intervalDays.intValue();
            if (n < 1) {
                n = 1;
            }
            long between = ChronoUnit.DAYS.between(sentOn, today);
            return between < n;
        }
        return true;
    }

    /** Chosen day, or the last day of a shorter month. */
    public static boolean dayMatches(Integer dayOfMonth, LocalDate today) {
        if (dayOfMonth == null || today == null || dayOfMonth.intValue() < 1) {
            return false;
        }
        int last = today.lengthOfMonth();
        int day = dayOfMonth.intValue();
        if (day > last) {
            day = last;
        }
        return today.getDayOfMonth() == day;
    }

    /**
     * True when the promotion title or details share a word with the lead interest or CRM tags.
     */
    public static boolean interestMatches(String title, String details, String interest, String crmTags) {
        Set<String> promoWords = tokens(join(title, details));
        Set<String> leadWords = tokens(join(interest, crmTags));
        if (promoWords.isEmpty() || leadWords.isEmpty()) {
            return false;
        }
        for (String word : leadWords) {
            if (promoWords.contains(word)) {
                return true;
            }
        }
        return phraseHits(join(title, details), interest, crmTags);
    }

    /**
     * Send only an enabled, in-date promotion. Skip handover. Calendar modes wait for their day.
     * Interest mode sends once, when words overlap.
     */
    public static boolean shouldSend(Promotion promo, PromoScheduleMode mode, Integer dayOfMonth,
                                     Integer intervalDays, LocalDate runOn, boolean enabled,
                                     Lead lead, Instant lastSentAt, LocalDate today) {
        if (!enabled || promo == null || lead == null || today == null || mode == null) {
            return false;
        }
        if (!promo.runsOn(today)) {
            return false;
        }
        if (lead.isHandover()) {
            return false;
        }
        if (lead.getWaUser() == null || lead.getWaUser().trim().isEmpty()) {
            return false;
        }
        if (mode == PromoScheduleMode.INTEREST) {
            if (alreadySentThisPeriod(mode, intervalDays, today, lastSentAt)) {
                return false;
            }
            return interestMatches(promo.getTitle(), promo.getDetails(),
                    lead.getInterestTreatment(), lead.getCrmTags());
        }
        return calendarDue(mode, dayOfMonth, intervalDays, runOn, today, lastSentAt);
    }

    /** Title and details only, plus the clinic booking line. No price is added here. */
    public static String message(String title, String details, String bookLine) {
        StringBuilder sb = new StringBuilder();
        append(sb, title);
        append(sb, details);
        append(sb, bookLine);
        return sb.toString();
    }

    public static String modeApi(PromoScheduleMode mode) {
        if (mode == PromoScheduleMode.MONTHLY) {
            return "monthly";
        }
        if (mode == PromoScheduleMode.EVERY_N_DAYS) {
            return "every-n-days";
        }
        if (mode == PromoScheduleMode.ONCE) {
            return "once";
        }
        if (mode == PromoScheduleMode.INTEREST) {
            return "interest";
        }
        return "";
    }

    public static PromoScheduleMode parseMode(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new IllegalArgumentException("Mode must be monthly, every-n-days, once, or interest");
        }
        String m = raw.trim().toLowerCase(Locale.ENGLISH).replace('_', '-');
        if ("monthly".equals(m)) {
            return PromoScheduleMode.MONTHLY;
        }
        if ("every-n-days".equals(m) || "everyn-days".equals(m) || "interval".equals(m)) {
            return PromoScheduleMode.EVERY_N_DAYS;
        }
        if ("once".equals(m) || "date".equals(m)) {
            return PromoScheduleMode.ONCE;
        }
        if ("interest".equals(m) || "interest-match".equals(m)) {
            return PromoScheduleMode.INTEREST;
        }
        throw new IllegalArgumentException("Mode must be monthly, every-n-days, once, or interest");
    }

    private static boolean phraseHits(String promo, String interest, String crmTags) {
        String blob = promo == null ? "" : promo.toLowerCase(Locale.ENGLISH);
        if (containsPhrase(blob, interest)) {
            return true;
        }
        if (crmTags == null) {
            return false;
        }
        String[] parts = crmTags.split(",");
        for (int i = 0; i < parts.length; i++) {
            if (containsPhrase(blob, parts[i])) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsPhrase(String blob, String phrase) {
        if (phrase == null) {
            return false;
        }
        String p = phrase.trim().toLowerCase(Locale.ENGLISH);
        if (p.length() < 3 || STOP.contains(p)) {
            return false;
        }
        return blob.contains(p);
    }

    private static Set<String> tokens(String text) {
        Set<String> out = new HashSet<String>();
        if (text == null || text.trim().isEmpty()) {
            return out;
        }
        String[] parts = text.toLowerCase(Locale.ENGLISH).split("[^\\p{L}\\p{N}]+");
        for (int i = 0; i < parts.length; i++) {
            String word = parts[i];
            if (word.length() < 3 || STOP.contains(word)) {
                continue;
            }
            out.add(word);
        }
        return out;
    }

    private static String join(String a, String b) {
        String left = a == null ? "" : a;
        String right = b == null ? "" : b;
        return left + " " + right;
    }

    private static void append(StringBuilder sb, String part) {
        if (part == null || part.trim().isEmpty()) {
            return;
        }
        if (sb.length() > 0) {
            sb.append("\n\n");
        }
        sb.append(part.trim());
    }
}
