package com.clinicbot.util;

/**
 * Language of one customer message. Han script is Chinese, Malay function words
 * and the Malay phrases already used by chat rules are Malay, otherwise English.
 * A message that is too short to tell, or only a name or number, returns null
 * so the caller keeps the tenant locale. No model call.
 */
public final class LanguageDetector {

    /** Under this many characters the script and words are not enough to tell. */
    static final int MIN_SIGNAL_CHARS = 8;

    /**
     * Malay function words plus the Malay signals already matched by booking,
     * promo, emotion, and handover. Whole words only, via {@link Keywords}.
     */
    private static final String[] MALAY = {
            "saya", "awak", "anda", "kami", "kita", "boleh", "nak", "mahu", "hendak",
            "tidak", "bukan", "untuk", "dengan", "daripada", "kepada", "bagaimana",
            "tolong", "sila", "sudah", "belum", "jangan", "kenapa", "mengapa",
            "kalau", "sebab", "tetapi", "tapi", "juga", "sahaja", "terima kasih",
            "apa", "macam", "tak", "esok", "harini", "lah",
            "takut", "sakit", "mahal", "murah", "marah", "lambat", "gembira", "malu",
            "beza", "keliru", "promosi", "diskaun", "tawaran", "tempah", "tempahan",
            "temujanji", "harga", "berapa", "pakej", "berminat", "sesuai", "nak buat",
            "nak datang", "bila boleh datang", "jumpa doktor", "berapa sesi",
            "mengandung", "hamil", "menyusu", "menyusukan", "kecemasan", "pengsan",
            "sesak nafas", "susah bernafas", "sakit dada", "sakit teruk",
            "komplikasi", "jangkitan", "nanah", "berdarah", "alahan", "bengkak",
            "melepuh", "kesan sampingan", "lepas rawatan", "selepas rawatan",
            "preskripsi", "antibiotik", "ubat apa", "boleh makan ubat",
            "kencing manis", "sakit jantung", "kanser", "sawan", "sejarah perubatan",
            "peguam", "saman", "polis", "mahkamah", "pulangkan duit", "bayar balik",
            "duit balik", "aduan", "mengadu", "tak puas", "tak puas hati",
            "kenapa lama", "boleh kurang", "kurang sikit", "murah sikit", "tak sabar"
    };

    /** Enough to tell a short English sentence from a personal name. */
    private static final String[] ENGLISH_FUNCTION = {
            "a", "an", "the", "i", "me", "my", "you", "your", "we", "our",
            "is", "are", "was", "were", "am", "be", "do", "does", "did",
            "can", "could", "would", "should", "will", "please",
            "want", "need", "how", "what", "when", "where", "why", "who", "which",
            "this", "that", "it", "for", "of", "to", "and", "or", "in", "on", "at",
            "with", "about", "from", "have", "has", "had", "not", "no", "yes",
            "help", "thanks", "thank", "hello", "hi", "much", "many"
    };

    private LanguageDetector() {
    }

    /**
     * @return {@code zh}, {@code ms}, {@code en}, or null when {@code tenantLocale} should be used
     */
    public static String detect(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (hasHan(trimmed)) {
            return "zh";
        }
        if (trimmed.codePointCount(0, trimmed.length()) < MIN_SIGNAL_CHARS || phoneOrNumber(trimmed)) {
            return null;
        }
        String lower = trimmed.toLowerCase();
        if (Keywords.any(lower, MALAY)) {
            return "ms";
        }
        if (nameOnly(trimmed, lower)) {
            return null;
        }
        return "en";
    }

    /** Detected language, or the tenant locale when the message does not say. */
    public static String resolve(String text, String tenantLocale) {
        String detected = detect(text);
        return detected == null ? normalize(tenantLocale) : detected;
    }

    public static String normalize(String tenantLocale) {
        if (tenantLocale == null) {
            return "en";
        }
        String code = tenantLocale.trim().toLowerCase();
        if (code.isEmpty()) {
            return "en";
        }
        if (code.startsWith("ms") || code.startsWith("my") || code.startsWith("bm")) {
            return "ms";
        }
        if (code.startsWith("zh")) {
            return "zh";
        }
        return "en";
    }

    private static boolean hasHan(String text) {
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            if ((cp >= 0x4E00 && cp <= 0x9FFF)
                    || (cp >= 0x3400 && cp <= 0x4DBF)
                    || (cp >= 0xF900 && cp <= 0xFAFF)) {
                return true;
            }
            i += Character.charCount(cp);
        }
        return false;
    }

    /** Digits with phone punctuation only, so a WhatsApp number is not a language. */
    private static boolean phoneOrNumber(String text) {
        int digits = 0;
        int letters = 0;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            if (cp >= '0' && cp <= '9') {
                digits++;
            } else if (Character.isLetter(cp)) {
                letters++;
            }
            i += Character.charCount(cp);
        }
        return letters == 0 && digits >= 3;
    }

    /** One to four letter-words and no English or Malay function word. */
    private static boolean nameOnly(String text, String lower) {
        String[] parts = text.split("\\s+");
        if (parts.length < 1 || parts.length > 4) {
            return false;
        }
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].matches("\\p{L}[\\p{L}.'\\-]*")) {
                return false;
            }
        }
        return !Keywords.any(lower, ENGLISH_FUNCTION);
    }
}
