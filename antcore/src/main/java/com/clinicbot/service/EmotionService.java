package com.clinicbot.service;

import org.springframework.stereotype.Service;

@Service
public class EmotionService {

    public String classify(String text) {
        if (text == null) {
            return "neutral";
        }
        String t = text.toLowerCase();
        if (containsAny(t, "scared", "afraid", "takut", "sakit", "hurt", "pain", "side effect")) {
            return "anxious";
        }
        if (containsAny(t, "expensive", "mahal", "cheap", "murah", "promo", "price", "harga")) {
            return "price_sensitive";
        }
        if (containsAny(t,
                "fuck", "fucking", "what the fuck", "wat the fuck", "wtf",
                "shit", "bullshit", "damn", "scam", "sue", "report you",
                "worst", "useless", "stupid", "idiot",
                "complaint", "complain", "complaint u",
                "bodoh", "sial", "babi", "pukimak", "cibai")) {
            return "angry";
        }
        if (containsAny(t,
                "angry", "marah", "nobody reply", "lambat", "frustrated",
                "annoyed", "fed up", "so slow", "waiting", "too long",
                "again and again", "still waiting", "tak puas", "kenapa lama", "fedup")) {
            return "frustrated";
        }
        if (containsAny(t, "excited", "wedding", "holiday", "tak sabar", "gembira")) {
            return "excited";
        }
        if (containsAny(t, "embarrass", "malu", "insecure", "ugly")) {
            return "insecure";
        }
        if (containsAny(t, "difference", "beza", "confused", "keliru", "which")) {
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
