package com.clinicbot.service;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Sensitive-data guard for curated + customer memory.
 *
 * <p>Memory must never become a store for IC numbers, payment card details,
 * passwords/OTP, or a customer's medical detail. Tenant (business) memory
 * may describe services/policies in general, but identifiers and secrets
 * are rejected. Customer memory is stricter: medical detail about the
 * person is excluded/masked and never injected into a prompt.
 */
public final class MemorySafety {

    private static final Pattern IC = Pattern.compile("\\b\\d{6}-\\d{2}-\\d{4}\\b");
    private static final Pattern IC_COMPACT = Pattern.compile("(?i)\\b(ic|mykad|nric)\\b[^0-9]{0,12}\\d{12}\\b");
    private static final Pattern CARD = Pattern.compile("\\b(?:\\d[ -]?){13,19}\\b");
    private static final Pattern SECRET = Pattern.compile(
            "(?i)\\b(password|passwd|otp|one[- ]time code|pin code|cvv|api[_ -]?key|access[_ -]?token|secret key)\\b");
    private static final Pattern MEDICAL = Pattern.compile(
            "(?i)\\b(diagnosed|diagnosis|diabetes|hypertension|pregnan\\w*|medication|prescription|"
                    + "allergic|allergy|asthma|eczema|acne scar\\w*|blood pressure|cholesterol|"
                    + "mental health|depression|anxiety disorder|surgery|operation scar)\\b"
                    + "|糖尿病|高血压|怀孕|过敏|哮喘|处方|药物|诊断"
                    + "|kencing manis|darah tinggi|mengandung|alahan|asma|ubat|diagnosis");

    private MemorySafety() {
    }

    /** True when text carries an IC, card, or secret that must not be memorised. */
    public static boolean containsIdentifierOrSecret(String text) {
        if (text == null) {
            return false;
        }
        if (IC.matcher(text).find() || IC_COMPACT.matcher(text).find() || SECRET.matcher(text).find()) {
            return true;
        }
        java.util.regex.Matcher m = CARD.matcher(text);
        while (m.find()) {
            String digits = m.group().replaceAll("[^0-9]", "");
            // Dates/times and RM amounts are short; a 13-19 digit run is a card/account.
            if (digits.length() >= 13 && digits.length() <= 19) {
                return true;
            }
        }
        return false;
    }

    public static boolean containsMedicalDetail(String text) {
        return text != null && MEDICAL.matcher(text).find();
    }

    /** Customer-memory rule: identifiers, secrets and medical detail are excluded. */
    public static boolean unsafeForCustomerMemory(String text) {
        return containsIdentifierOrSecret(text) || containsMedicalDetail(text);
    }

    /** Throw a staff-readable error when curated memory would store a secret/IC/card. */
    public static void requireSafeTenantMemory(String title, String content) {
        if (containsIdentifierOrSecret(title) || containsIdentifierOrSecret(content)) {
            throw new IllegalArgumentException(
                    "Memory cannot store IC numbers, payment card details, passwords or codes. "
                            + "Remove that detail and save the business fact only.");
        }
    }

    public static void requireSafeCustomerMemory(String text) {
        if (unsafeForCustomerMemory(text)) {
            throw new IllegalArgumentException(
                    "Customer memory cannot store IC numbers, payment details, passwords/codes "
                            + "or medical detail. Remove that detail and save preferences only.");
        }
    }

    /** Mask identifiers in any legacy/stored text before it is shown or prompted. */
    public static String mask(String text) {
        if (text == null) {
            return "";
        }
        String out = IC.matcher(text).replaceAll("[IC]");
        out = out.replaceAll("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b", "[email]");
        java.util.regex.Matcher m = CARD.matcher(out);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String digits = m.group().replaceAll("[^0-9]", "");
            m.appendReplacement(sb, digits.length() >= 13 ? "[number]" : java.util.regex.Matcher.quoteReplacement(m.group()));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    static String lower(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT);
    }
}
