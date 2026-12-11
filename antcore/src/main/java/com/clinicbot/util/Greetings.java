package com.clinicbot.util;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Short, whole-message greetings. Keeps "Halo" from being answered as the Halo laser treatment.
 */
public final class Greetings {

    private static final Set<String> ONLY = new HashSet<String>(Arrays.asList(
            "hi", "hii", "hiii", "hello", "helo", "hellow", "hey", "heyy", "yo",
            "halo", "hai", "hola",
            "good morning", "good afternoon", "good evening", "good night",
            "morning", "gm",
            "selamat pagi", "selamat petang", "selamat malam", "selamat siang",
            "你好", "您好", "哈喽", "哈啰", "哈咯", "哈罗", "哈囉", "嗨", "早", "早上好", "晚上好"
    ));

    private Greetings() {
    }

    /** True when the whole message is only a greeting (optional trailing punctuation). */
    public static boolean isOnly(String text) {
        if (text == null) {
            return false;
        }
        String t = text.trim();
        if (t.isEmpty() || t.length() > 40) {
            return false;
        }
        t = t.toLowerCase();
        t = t.replaceAll("[!?.…,~]+$", "").trim();
        t = t.replaceAll("\\s+", " ");
        if (t.isEmpty()) {
            return false;
        }
        return ONLY.contains(t);
    }
}
