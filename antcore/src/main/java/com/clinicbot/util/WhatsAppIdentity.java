package com.clinicbot.util;

import java.util.regex.Pattern;

/**
 * WhatsApp username identity (BSUID). A customer who adopted a username can
 * arrive with no phone number: the webhook omits {@code from}/{@code wa_id}
 * and carries a business-scoped user ID in {@code from_user_id} /
 * {@code contacts[].user_id} (e.g. {@code MY.13491208655302741918}), plus
 * {@code contacts[].profile.username}. Replies to such a customer go in the
 * Messages API {@code recipient} field, never {@code to}.
 */
public final class WhatsAppIdentity {

    private static final Pattern BSUID =
            Pattern.compile("^[A-Z]{2}\\.(ENT\\.)?[A-Za-z0-9]{4,128}$");

    private WhatsAppIdentity() {
    }

    public static boolean isBsuid(String value) {
        return value != null && BSUID.matcher(value.trim()).matches();
    }

    /** First non-blank candidate, trimmed; null when all blank. */
    public static String first(String... candidates) {
        if (candidates != null) {
            for (String candidate : candidates) {
                if (candidate != null && !candidate.trim().isEmpty()) {
                    return candidate.trim();
                }
            }
        }
        return null;
    }
}
