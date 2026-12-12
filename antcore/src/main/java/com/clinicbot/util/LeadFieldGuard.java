package com.clinicbot.util;

import java.util.Locale;

/**
 * Stops free-text chat lines (interest, greetings, questions) from being stored as
 * name / phone / occupation / concern. WhatsApp profile names and real phone numbers pass.
 */
public final class LeadFieldGuard {

    private LeadFieldGuard() {
    }

    /** A person's name: short, not a phone, not an interest or greeting line. */
    public static boolean validPersonName(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        if (trimmed.length() < 2 || trimmed.length() > 60) {
            return false;
        }
        if (PhoneNumbers.valid(trimmed) && digitRatio(trimmed) > 0.5d) {
            return false;
        }
        if (wordCount(trimmed) > 6) {
            return false;
        }
        if (looksLikeInterestOrQuestion(trimmed) || looksLikeGreetingOnly(trimmed)) {
            return false;
        }
        int letters = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isLetter(trimmed.charAt(i))) {
                letters++;
            }
        }
        return letters >= 2;
    }

    /** Only real phone numbers — never a sentence. */
    public static boolean validContactPhone(String value) {
        return PhoneNumbers.valid(value);
    }

    public static boolean validOccupation(String value) {
        if (blank(value) || value.trim().length() > 80) {
            return false;
        }
        String trimmed = value.trim();
        return !looksLikeInterestOrQuestion(trimmed) && !looksLikeGreetingOnly(trimmed)
                && !PhoneNumbers.valid(trimmed);
    }

    public static boolean validMainConcern(String value) {
        if (blank(value) || value.trim().length() > 200) {
            return false;
        }
        String trimmed = value.trim();
        return !looksLikeGreetingOnly(trimmed) && !looksLikeInterestOrQuestion(trimmed);
    }

    /** Age in years, 1–120 (allows "28 years old"). */
    public static boolean validAge(String value) {
        String digits = ageDigits(value);
        if (digits == null) {
            return false;
        }
        int age = Integer.parseInt(digits);
        return age >= 1 && age <= 120;
    }

    public static String normalizeAge(String value) {
        String digits = ageDigits(value);
        return digits == null ? null : digits;
    }

    public static boolean validGender(String value) {
        if (blank(value) || value.trim().length() > 40) {
            return false;
        }
        String trimmed = value.trim();
        return !looksLikeInterestOrQuestion(trimmed) && !looksLikeGreetingOnly(trimmed)
                && !PhoneNumbers.valid(trimmed) && !validAge(trimmed);
    }

    public static boolean validLocation(String value) {
        if (blank(value) || value.trim().length() > 120) {
            return false;
        }
        String trimmed = value.trim();
        return !looksLikeInterestOrQuestion(trimmed) && !looksLikeGreetingOnly(trimmed)
                && !PhoneNumbers.valid(trimmed);
    }

    public static boolean validBudget(String value) {
        if (blank(value) || value.trim().length() > 80) {
            return false;
        }
        String trimmed = value.trim();
        if (looksLikeGreetingOnly(trimmed) || looksLikeInterestOrQuestion(trimmed)) {
            return false;
        }
        // Prefer a number / currency amount; allow short phrases like "under 1k".
        return trimmed.matches("(?i).*\\d.*") || trimmed.length() >= 2;
    }

    public static boolean validPreferredDay(String value) {
        return validShortAnswer(value) && value.trim().length() <= 60;
    }

    public static boolean validPreferredTime(String value) {
        return validShortAnswer(value) && value.trim().length() <= 40;
    }

    /** Generic short booking answer (referral, visit type, past treatments). */
    public static boolean validShortAnswer(String value) {
        if (blank(value) || value.trim().length() > 200) {
            return false;
        }
        String trimmed = value.trim();
        return trimmed.length() >= 2 && !looksLikeGreetingOnly(trimmed)
                && !PhoneNumbers.valid(trimmed);
    }

    /** Malaysian IC: 12 digits, optional dashes (YYMMDD-PB-####). */
    public static boolean validIc(String value) {
        if (blank(value)) {
            return false;
        }
        String digits = value.trim().replaceAll("[^0-9]", "");
        return digits.length() == 12;
    }

    private static String ageDigits(String value) {
        if (blank(value)) {
            return null;
        }
        String trimmed = value.trim().toLowerCase(Locale.ROOT)
                .replaceAll("(?i)\\s*years?\\s*(old)?\\s*", " ")
                .replaceAll("(?i)\\s*tahun\\s*", " ")
                .trim();
        if (!trimmed.matches("\\d{1,3}")) {
            return null;
        }
        return trimmed;
    }

    public static boolean looksLikeInterestOrQuestion(String value) {
        if (blank(value)) {
            return false;
        }
        String t = value.toLowerCase(Locale.ROOT);
        if (t.contains("?") || t.contains("？")) {
            return true;
        }
        return Keywords.any(t,
                "interested", "interest in", "minat", "i want", "want to", "how much", "how many",
                "price", "harga", "berapa", "book", "appointment",
                "promo", "discount", "i'm interested", "i am interested", "i m interested");
    }

    public static boolean looksLikeGreetingOnly(String value) {
        if (blank(value)) {
            return false;
        }
        String t = value.trim().toLowerCase(Locale.ROOT).replaceAll("[!?.…,~？]+$", "").trim();
        if (t.length() > 24) {
            return false;
        }
        return Keywords.any(t,
                "hi", "hii", "hello", "hey", "halo", "hai", "yo", "gm",
                "good morning", "good afternoon", "good evening",
                "你好", "您好", "哈咯", "哈喽", "哈罗", "嗨",
                "selamat pagi", "selamat petang", "selamat malam");
    }

    private static int wordCount(String text) {
        String[] parts = text.trim().split("\\s+");
        int n = 0;
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].isEmpty()) {
                n++;
            }
        }
        return n;
    }

    private static double digitRatio(String text) {
        if (text.isEmpty()) {
            return 0;
        }
        int digits = 0;
        for (int i = 0; i < text.length(); i++) {
            if (Character.isDigit(text.charAt(i))) {
                digits++;
            }
        }
        return (double) digits / (double) text.length();
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
