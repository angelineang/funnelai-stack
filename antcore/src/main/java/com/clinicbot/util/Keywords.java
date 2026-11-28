package com.clinicbot.util;

import java.util.regex.Pattern;

/** Whole-word phrase matching, so "sue" does not match "issue" and "pus" does not match "campus". */
public final class Keywords {

    private Keywords() {
    }

    public static boolean any(String lowerText, String... phrases) {
        if (lowerText == null || lowerText.isEmpty()) {
            return false;
        }
        for (String phrase : phrases) {
            if (Pattern.compile("(?<![a-z0-9])" + Pattern.quote(phrase) + "(?![a-z0-9])").matcher(lowerText).find()) {
                return true;
            }
        }
        return false;
    }
}
