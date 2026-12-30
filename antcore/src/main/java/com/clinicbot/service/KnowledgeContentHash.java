package com.clinicbot.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * SHA-256 identity for knowledge text. Normalization is deliberately small:
 * NUL bytes removed, line endings unified, outer whitespace trimmed, and
 * trailing spaces on each line dropped, so re-uploading the same file (or
 * the same text with different line endings) hashes identically while any
 * real wording or price change produces a different hash.
 */
public final class KnowledgeContentHash {

    private KnowledgeContentHash() {
    }

    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String unified = text.replace('\u0000', ' ').replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = unified.split("\n", -1);
        StringBuilder out = new StringBuilder(unified.length());
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int end = line.length();
            while (end > 0 && (line.charAt(end - 1) == ' ' || line.charAt(end - 1) == '\t')) {
                end--;
            }
            if (i > 0) {
                out.append('\n');
            }
            out.append(line, 0, end);
        }
        return out.toString().trim();
    }

    /** Hex SHA-256 of the normalized text; empty text hashes the empty string. */
    public static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(normalize(text).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hashed.length * 2);
            for (int i = 0; i < hashed.length; i++) {
                hex.append(Character.forDigit((hashed[i] >> 4) & 0xF, 16));
                hex.append(Character.forDigit(hashed[i] & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            // SHA-256 is guaranteed on every JVM; never store a fake hash.
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
