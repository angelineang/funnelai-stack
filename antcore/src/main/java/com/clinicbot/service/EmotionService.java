package com.clinicbot.service;

import org.springframework.stereotype.Service;

@Service
public class EmotionService {

    public String classify(String text) {
        if (text == null) {
            return "neutral";
        }
        String t = text.toLowerCase();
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
        if (containsAny(t, "excited", "wedding", "holiday", "tak sabar", "gembira", "开心")) {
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

    private boolean containsAny(String text, String... words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }
}
