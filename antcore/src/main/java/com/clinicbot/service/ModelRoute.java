package com.clinicbot.service;

import java.util.Arrays;
import java.util.List;

/**
 * Picks the chat model for one customer message.
 * With no company keys, the platform route is used: a photo goes to Gemini,
 * a short question to ChatGPT, and a longer or technical question to Claude.
 */
public final class ModelRoute {

    public static final List<String> PLATFORM = Arrays.asList("gemini", "openai", "claude");

    private static final String[] IMAGE = {"gemini", "openai", "grok", "claude", "qwen", "deepseek", "llama"};
    private static final String[] GENERAL = {"openai", "grok", "qwen", "llama", "gemini", "deepseek", "claude"};
    private static final String[] TECHNICAL = {"claude", "deepseek", "grok", "openai", "qwen", "gemini", "llama"};
    private static final String[] TECHNICAL_WORDS = {
            "peel", "retinol", "ingredient", "aftercare", "procedure", "compare", "comparison",
            "contraindication", "dosage", "how does", "why ", "versus", " vs ", "treatment", "protocol"
    };

    private ModelRoute() {
    }

    public static boolean image(String text) {
        if (text == null) {
            return false;
        }
        String value = text.trim().toLowerCase();
        return value.startsWith("[image]") || value.startsWith("[photo]");
    }

    public static boolean technical(String text) {
        if (text == null) {
            return false;
        }
        String value = text.trim().toLowerCase();
        if (value.isEmpty()) {
            return false;
        }
        int words = value.split("\\s+").length;
        if (words > 12) {
            return true;
        }
        for (String word : TECHNICAL_WORDS) {
            if (value.contains(word)) {
                return true;
            }
        }
        return false;
    }

    /** A null or empty enabled list means the platform route. */
    public static String choose(String question, List<String> enabled) {
        List<String> pool = enabled == null || enabled.isEmpty() ? PLATFORM : enabled;
        String[] order = image(question) ? IMAGE : technical(question) ? TECHNICAL : GENERAL;
        for (String id : order) {
            if (pool.contains(id)) {
                return id;
            }
        }
        return pool.get(0);
    }
}
