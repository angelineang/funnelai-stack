package com.clinicbot.util;

/**
 * Helpers for greeting reply copy (i18n fallback keys).
 * Detecting whether a message is a greeting is done by {@link com.clinicbot.service.SemanticGreetingService}
 * (OpenAI embed + cosine vs prototypes) — not a hardcoded phrase list on the customer text.
 */
public final class Greetings {

    public enum Kind {
        MORNING,
        AFTERNOON,
        EVENING,
        GENERAL
    }

    /** i18n keys for rotating warm general hellos (not time-of-day). */
    public static final String[] WARM_KEYS = {
            "bot.greeting.warm1",
            "bot.greeting.warm2",
            "bot.greeting.warm3",
            "bot.greeting.warm4"
    };

    private Greetings() {
    }

    /**
     * Best-effort time-of-day hint from the customer's text for i18n fallback only.
     * Does not decide whether the message is a greeting.
     */
    public static Kind kind(String text) {
        String t = normalized(text);
        if (t == null) {
            return Kind.GENERAL;
        }
        if (t.contains("morning") || t.contains("pagi") || t.contains("早上") || t.equals("早") || t.equals("gm")) {
            return Kind.MORNING;
        }
        if (t.contains("afternoon") || t.contains("petang") || t.contains("siang") || t.contains("下午")) {
            return Kind.AFTERNOON;
        }
        if (t.contains("evening") || t.contains("night") || t.contains("malam") || t.contains("晚上") || t.contains("晚安")) {
            return Kind.EVENING;
        }
        return Kind.GENERAL;
    }

    /** Message key for fallback greeting copy. */
    public static String replyKey(String text, int warmIndex) {
        Kind kind = kind(text);
        if (kind == Kind.MORNING) {
            return "bot.greeting.morning";
        }
        if (kind == Kind.AFTERNOON) {
            return "bot.greeting.afternoon";
        }
        if (kind == Kind.EVENING) {
            return "bot.greeting.evening";
        }
        int i = warmIndex % WARM_KEYS.length;
        if (i < 0) {
            i += WARM_KEYS.length;
        }
        return WARM_KEYS[i];
    }

    static String normalized(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim();
        if (t.isEmpty() || t.length() > 48) {
            return null;
        }
        t = t.toLowerCase();
        t = t.replaceAll("[!?.…,~？]+$", "").trim();
        t = t.replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }
}
