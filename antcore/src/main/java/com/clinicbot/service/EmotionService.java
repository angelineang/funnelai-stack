package com.clinicbot.service;

import com.clinicbot.service.OpenAiClientService.LlmResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Keyword-first emotion labels, then a short LLM classify when keywords miss (neutral).
 * Labels stay stable for tone + handover: angry, frustrated, sad, anxious, price_sensitive,
 * excited, insecure, confused, disinterested, neutral.
 */
@Service
public class EmotionService {

    private static final Logger log = LoggerFactory.getLogger(EmotionService.class);

    private static final Set<String> LABELS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "angry", "frustrated", "sad", "anxious", "price_sensitive",
            "excited", "insecure", "confused", "disinterested", "neutral")));

    private static final String SYSTEM = "You classify one clinic customer WhatsApp message emotion. "
            + "Reply with exactly one label from this list and nothing else: "
            + "angry, frustrated, sad, anxious, price_sensitive, excited, insecure, confused, disinterested, neutral. "
            + "excited = eager, keen to book/try, ready to proceed, asking when/how to start. "
            + "disinterested = cold, not interested, maybe later, just browsing, low interest. "
            + "price_sensitive = focused on price, cheap, expensive, promo. "
            + "Use EN, Bahasa Malaysia, or Chinese cues. No punctuation, no explanation.";

    private final OpenAiClientService openAiClientService;

    public EmotionService(OpenAiClientService openAiClientService) {
        this.openAiClientService = openAiClientService;
    }

    /** Test-only: keyword path without LLM. */
    EmotionService() {
        this(null);
    }

    /**
     * Hybrid: keywords first; if neutral, ask the cheap platform chat model.
     * Failures stay {@code neutral}.
     */
    public String classify(String text) {
        String keyword = classifyKeywords(text);
        if (!"neutral".equals(keyword)) {
            return keyword;
        }
        return classifyWithLlm(text);
    }

    /** Keyword-only path (unit tests and fast hits). */
    public String classifyKeywords(String text) {
        if (text == null) {
            return "neutral";
        }
        String t = text.toLowerCase(Locale.ROOT);
        if (containsAny(t,
                "fuck", "fucking", "what the fuck", "wat the fuck", "wtf",
                "shit", "bullshit", "damn", "scam", "sue", "report you",
                "worst", "useless", "stupid", "idiot",
                "complaint", "complain", "complaint u",
                "bodoh", "sial", "babi", "pukimak", "cibai",
                "投诉", "骗子")) {
            return "angry";
        }
        if (containsAny(t,
                "angry", "marah", "nobody reply", "lambat", "frustrated",
                "annoyed", "fed up", "so slow", "waiting", "too long",
                "again and again", "still waiting", "tak puas", "kenapa lama", "fedup",
                "太慢", "生气", "等太久")) {
            return "frustrated";
        }
        // Sad / upset about appearance or skin — before anxious so "so sad" is not missed.
        if (containsAny(t, "sad", "so sad", "cry", "crying", "tears", "upset", "depressed",
                "heartbroken", "miserable", "like dying", "feel ugly", "hate my skin",
                "sedih", "menangis", "sedihnya", "伤心", "难过", "难受", "想哭", "哭")) {
            return "sad";
        }
        if (containsAny(t, "scared", "afraid", "takut", "sakit", "hurt", "pain", "side effect",
                "worried", "worry", "rashes", "rash",
                "害怕", "疼痛", "副作用", "担心")) {
            return "anxious";
        }
        if (containsAny(t, "expensive", "mahal", "cheap", "murah", "promo", "price", "harga",
                "太贵", "价格", "多少钱")) {
            return "price_sensitive";
        }
        // Cold / low interest before eager phrases so "not interested" is not excited.
        if (containsAny(t,
                "not interested", "no interest", "not really", "maybe later", "maybe next time",
                "just looking", "just browsing", "no need", "don't want", "dont want",
                "not now", "not yet", "forget it", "never mind", "nevermind",
                "tak minat", "tak nak", "nanti dulu", "lain kali", "tengok dulu",
                "没兴趣", "再说", "看看而已", "不需要", "不用了")) {
            return "disinterested";
        }
        // Eager / ready to book — match energy with excited tone.
        if (containsAny(t,
                "excited", "wedding", "holiday", "tak sabar", "gembira", "开心",
                "can't wait", "cant wait", "want to book", "wan book", "wanna book",
                "ready to book", "book now", "book appointment", "nak book", "nak try",
                "want to try", "wanna try", "when can i", "when can we", "how soon",
                "i'm in", "im in", "let's do it", "lets do it", "sign me up",
                "very interested", "i'm interested", "im interested", "keen", "eager",
                "berminat", "sangat minat", "mahu cuba", "nak buat",
                "想预约", "想试试", "想试", "马上", "尽快")) {
            return "excited";
        }
        if (containsAny(t, "embarrass", "malu", "insecure", "ugly", "自卑")) {
            return "insecure";
        }
        if (containsAny(t, "difference", "beza", "confused", "keliru", "which", "搞不懂")) {
            return "confused";
        }
        return "neutral";
    }

    private String classifyWithLlm(String text) {
        if (openAiClientService == null || text == null || text.trim().isEmpty()) {
            return "neutral";
        }
        try {
            LlmResult result = openAiClientService.classifyShort(SYSTEM, "message=" + text.trim());
            if (result == null || result.isError()) {
                return "neutral";
            }
            String label = parseLabel(result.getContent());
            return label == null ? "neutral" : label;
        } catch (RuntimeException e) {
            log.warn("Emotion LLM classify failed open to neutral: {}", e.getMessage());
            return "neutral";
        }
    }

    /** Accepts a single label word; ignores punctuation / extra text. */
    static String parseLabel(String raw) {
        if (raw == null) {
            return null;
        }
        String t = raw.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) {
            return null;
        }
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isLetter(c) || c == '_') {
                word.append(c);
            } else if (word.length() > 0) {
                break;
            }
        }
        String label = word.toString();
        return LABELS.contains(label) ? label : null;
    }

    private boolean containsAny(String text, String... words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }
}
