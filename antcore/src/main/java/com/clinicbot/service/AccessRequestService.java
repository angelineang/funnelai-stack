package com.clinicbot.service;

import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** Turns a public "Request access" submission into an email for admin@antcore.ai. */
@Service
public class AccessRequestService {

    public static final String ADMIN = "admin@antcore.ai";

    private static final ZoneId KUALA_LUMPUR = ZoneId.of("Asia/Kuala_Lumpur");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a");

    private final AccessRequestMail mail;

    public AccessRequestService(AccessRequestMail mail) {
        this.mail = mail;
    }

    public void request(String email, String plan) {
        String clean = mailbox(email);
        if (clean == null) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        if (!mail.configured()) {
            throw new IllegalStateException("Access requests are not set up on this server yet.");
        }
        String chosen = planLabel(plan);
        try {
            mail.send(clean, subject(clean), body(clean, chosen, ZonedDateTime.now(KUALA_LUMPUR)));
        } catch (RuntimeException ex) {
            if (ex instanceof IllegalStateException) {
                throw (IllegalStateException) ex;
            }
            throw new IllegalStateException("The access request could not be sent. Try again in a moment.");
        }
    }

    static String mailbox(String email) {
        String clean = PasswordResetAddresses.mailbox(email);
        if (clean == null || clean.length() > 200) {
            return null;
        }
        for (int i = 0; i < clean.length(); i++) {
            if (clean.charAt(i) < 32) {
                return null;
            }
        }
        return clean;
    }

    static String planLabel(String plan) {
        if (plan == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        String text = plan.trim();
        for (int i = 0; i < text.length() && out.length() < 40; i++) {
            char c = text.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || c == ' ') {
                out.append(c);
            }
        }
        String cleaned = out.toString().trim();
        if ("Free".equals(cleaned) || "Sprout".equals(cleaned) || "Grove".equals(cleaned) || "Agency".equals(cleaned)) {
            return cleaned;
        }
        if ("Canopy".equals(cleaned)) {
            return "Agency";
        }
        return "";
    }

    static String subject(String email) {
        return "Access request: " + email;
    }

    static String body(String email, String plan, ZonedDateTime when) {
        String chosen = plan == null || plan.isEmpty() ? "not chosen" : plan;
        String stamp = when == null ? "" : WHEN.format(when) + " (Malaysia time)";
        return "A visitor asked for access to Antcore.\n\n"
                + "Email: " + email + "\n"
                + "Plan: " + chosen + "\n"
                + "When: " + stamp + "\n\n"
                + "Reply to this email to reach them.";
    }
}
