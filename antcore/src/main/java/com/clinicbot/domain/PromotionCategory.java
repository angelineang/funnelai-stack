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

    /** A stamp card promo keeps a counter from 2 to 24. Other categories do not. */
    public static Integer stampGoal(String category, String raw) {
        if (!STAMP.equals(category)) {
            return null;
        }
        int value = 10;
        if (raw != null && !raw.trim().isEmpty()) {
            try {
                value = Integer.parseInt(raw.trim());
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Stamp goal must be from 2 to 24.");
            }
        }
        if (value < 2 || value > 24) {
            throw new IllegalArgumentException("Stamp goal must be from 2 to 24.");
        }
        return Integer.valueOf(value);
    }
}
