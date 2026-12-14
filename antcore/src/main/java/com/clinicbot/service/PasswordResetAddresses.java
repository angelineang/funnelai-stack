package com.clinicbot.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;

/** Picks a real mailbox and hashes the forgot-password link. Demo .local addresses are skipped. */
public final class PasswordResetAddresses {

    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordResetAddresses() {
    }

    public static final class Target {
        public final long id;
        public final String to;

        public Target(long id, String to) {
            this.id = id;
            this.to = to;
        }
    }

    /** Account email, then the username when that is an email, then the linked Google address. */
    public static String deliverable(String email, String username, String googleEmail) {
        String direct = mailbox(email);
        if (direct != null) {
            return direct;
        }
        String named = mailbox(username);
        if (named != null) {
            return named;
        }
        return mailbox(googleEmail);
    }

    public static String mailbox(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        int at = text.indexOf('@');
        if (at <= 0 || at >= text.length() - 1 || text.indexOf(' ') >= 0) {
            return null;
        }
        if (text.toLowerCase(Locale.ROOT).endsWith(".local")) {
            return null;
        }
        return text;
    }

    public static String newToken() {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    public static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(digest.length * 2);
            for (int i = 0; i < digest.length; i++) {
                out.append(String.format("%02x", Integer.valueOf(digest[i] & 0xff)));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available.");
        }
    }

    public static boolean usable(Instant expires, Instant now) {
        return expires != null && now != null && expires.isAfter(now);
    }
}
