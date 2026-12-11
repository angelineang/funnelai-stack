package com.clinicbot.util;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Short, whole-message greetings. Keeps "Halo" from being answered as the Halo laser treatment.
 */
public final class Greetings {

    public enum Kind {
        MORNING,
        AFTERNOON,
        EVENING,
        GENERAL
    }

    private static final Set<String> ONLY = new HashSet<String>(Arrays.asList(
            "hi", "hii", "hiii", "hello", "helo", "hellow", "hey", "heyy", "yo",
            "halo", "hai", "hola",
            "good morning", "good afternoon", "good evening", "good night",
            "morning", "gm",
            "selamat pagi", "selamat petang", "selamat malam", "selamat siang",
            "你好", "您好", "哈喽", "哈啰", "哈咯", "哈罗", "哈囉", "嗨",
            "早", "早上好", "下午好", "晚上好", "晚安"
    ));

    private static final Set<String> MORNING = new HashSet<String>(Arrays.asList(
            "good morning", "morning", "gm", "selamat pagi", "早", "早上好"
    ));

    private static final Set<String> AFTERNOON = new HashSet<String>(Arrays.asList(
            "good afternoon", "selamat petang", "selamat siang", "下午好"
    ));

    private static final Set<String> EVENING = new HashSet<String>(Arrays.asList(
            "good evening", "good night", "selamat malam", "晚上好", "晚安"
    ));

    /** i18n keys for rotating warm general hellos (not time-of-day). */
    public static final String[] WARM_KEYS = {
            "bot.greeting.warm1",
            "bot.greeting.warm2",
            "bot.greeting.warm3",
            "bot.greeting.warm4"
    };

    private Greetings() {
    }

    /** True when the whole message is only a greeting (optional trailing punctuation). */
    public static boolean isOnly(String text) {
        String t = normalized(text);
        return t != null && ONLY.contains(t);
    }

    /** Time-of-day kind when the customer used a morning/afternoon/evening hello; else GENERAL. */
    public static Kind kind(String text) {
        String t = normalized(text);
        if (t == null) {
            return Kind.GENERAL;
        }
        if (MORNING.contains(t)) {
            return Kind.MORNING;
        }
        if (AFTERNOON.contains(t)) {
            return Kind.AFTERNOON;
        }
        if (EVENING.contains(t)) {
            return Kind.EVENING;
        }
        return Kind.GENERAL;
    }

    /** Message key for this greeting: time-specific, or one of the warm rotating keys. */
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
        if (t.isEmpty() || t.length() > 40) {
            return null;
        }
        t = t.toLowerCase();
        t = t.replaceAll("[!?.…,~]+$", "").trim();
        t = t.replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }
}
