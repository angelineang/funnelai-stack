package com.clinicbot.util;

import java.util.Locale;

/** Masking for national IDs (Malaysian IC, passport-like identifiers) shown in the portal. */
public final class SensitiveIds {

    private SensitiveIds() {
    }

    /**
     * Malaysian IC (12 digits, optional dashes): keep the birthdate part only,
     * e.g. 901215-**-****. Generic identifiers: keep first 2 and last 2 chars,
     * mask the middle. Blank stays blank/null as given.
     */
    public static String maskIc(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return raw;
        }
        String digits = value.replaceAll("[^0-9]", "");
        if (digits.length() == 12 && value.replaceAll("[0-9\\- ]", "").isEmpty()) {
            return digits.substring(0, 6) + "-**-****";
        }
        String compact = value.replaceAll("\\s+", "");
        if (compact.length() <= 4) {
            return "****";
        }
        StringBuilder stars = new StringBuilder();
        for (int i = 0; i < Math.min(6, compact.length() - 4); i++) {
            stars.append('*');
        }
        return compact.substring(0, 2) + stars.toString()
                + compact.substring(compact.length() - 2);
    }

    /** True when a field id / question label names an IC or passport-like identifier. */
    public static boolean sensitiveLabel(String fieldOrLabel) {
        if (fieldOrLabel == null) {
            return false;
        }
        String key = fieldOrLabel.trim().toLowerCase(Locale.ROOT);
        return key.equals("ic") || key.equals("nric") || key.equals("mykad")
                || key.contains("passport") || key.contains("national id")
                || key.contains("identity card") || key.contains("身份证")
                || key.matches(".*\\bic\\b.*") || key.matches(".*\\bnric\\b.*");
    }

    /** Mask a value when its field/label is sensitive; otherwise return it unchanged. */
    public static String maskIfSensitive(String fieldOrLabel, String value) {
        return sensitiveLabel(fieldOrLabel) ? maskIc(value) : value;
    }
}
