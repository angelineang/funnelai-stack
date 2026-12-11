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
