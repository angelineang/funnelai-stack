package com.clinicbot.domain;

/** The four event kinds a company can put on a promotion. */
public final class PromotionCategory {

    public static final String BIRTHDAY = "birthday";
    public static final String GENERAL = "general";
    public static final String STAMP = "stamp";
    public static final String OTHER = "other";

    private PromotionCategory() {
    }

    public static boolean known(String raw) {
        String key = raw == null ? "" : raw.trim().toLowerCase();
        return BIRTHDAY.equals(key) || GENERAL.equals(key) || STAMP.equals(key) || OTHER.equals(key);
    }

    /** Blank stays general. Anything else must be one of the four kinds. */
    public static String require(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return GENERAL;
        }
        String key = raw.trim().toLowerCase();
        if (!known(key)) {
            throw new IllegalArgumentException("Choose a promotion category.");
        }
        return key;
    }
}
