package com.clinicbot.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One comparable form for a phone number: digits only, with the country code.
 * A leading 0 is read as a Malaysian local number (012-345 6789 becomes 60123456789).
 */
public final class PhoneNumbers {

    private static final int MIN_DIGITS = 9;
    private static final int MAX_DIGITS = 15;
    /** First run of digits in the text, allowing the usual separators inside it. */
    private static final Pattern RUN = Pattern.compile("\\+?\\d[\\d\\-\\s().]{6,20}\\d");

    private PhoneNumbers() {
    }

    /** Null when the text is not a usable phone number. */
    public static String canonical(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher run = RUN.matcher(raw);
        if (!run.find()) {
            return null;
        }
        String value = run.group().replaceAll("[^0-9]", "");
        if (value.startsWith("00")) {
            value = value.substring(2);
        } else if (value.startsWith("0")) {
            value = "60" + value.substring(1);
        }
        if (value.length() < MIN_DIGITS || value.length() > MAX_DIGITS || value.startsWith("0")) {
            return null;
        }
        return value;
    }

    public static boolean valid(String raw) {
        return canonical(raw) != null;
    }

    /** True when both texts are the same phone number, whatever the spacing or prefix. */
    public static boolean same(String a, String b) {
        String left = canonical(a);
        return left != null && left.equals(canonical(b));
    }

    /** Ways the same number may already be stored: 60123456789, +60123456789 and 0123456789. */
    public static List<String> storedForms(String canonical) {
        List<String> out = new ArrayList<String>();
        if (canonical == null) {
            return out;
        }
        out.add(canonical);
        out.add("+" + canonical);
        if (canonical.startsWith("60") && canonical.length() > 2) {
            out.add("0" + canonical.substring(2));
        }
        return out;
    }
}
