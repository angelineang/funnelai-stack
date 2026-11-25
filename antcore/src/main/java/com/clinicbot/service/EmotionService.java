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
        if (containsAny(t, "angry", "marah", "nobody reply", "lambat", "frustrated")) {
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
