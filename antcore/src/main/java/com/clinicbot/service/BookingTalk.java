package com.clinicbot.service;

import com.clinicbot.domain.Lead;

import java.util.Locale;
import java.util.regex.Pattern;

/** Short booking follow-up after the customer names a day, a time, or says yes. */
final class BookingTalk {

    private static final Pattern DAY = Pattern.compile(
            "(?i)\\b(today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday|"
                    + "esok|lusa|hari ini|isnin|selasa|rabu|khamis|jumaat|sabtu|ahad)\\b");
    private static final Pattern TIME = Pattern.compile(
            "(?i)\\b(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)|pukul\\s*\\d{1,2}(?:[:.]\\d{2})?)\\b");

    private BookingTalk() {
    }

    static boolean mentionsDay(String text) {
        return text != null && DAY.matcher(text).find();
    }

    static boolean mentionsTime(String text) {
        return text != null && TIME.matcher(text).find();
    }

    static boolean mentionsVisit(String text) {
        if (text == null) {
            return false;
        }
        String value = text.toLowerCase(Locale.ROOT);
        return value.contains("first time")
                || value.contains("first visit")
                || value.contains("kali pertama")
                || value.contains("existing customer")
                || value.contains("came before")
                || value.contains("pernah datang");
    }

    static boolean isYes(String text) {
        if (text == null) {
            return false;
        }
        String value = text.trim().toLowerCase(Locale.ROOT);
        return value.equals("yes")
                || value.equals("ya")
                || value.equals("ok")
                || value.equals("okay")
                || value.equals("yes please")
                || value.startsWith("yes ")
                || value.startsWith("yes,")
                || value.startsWith("ya ");
    }

    static boolean aboutBooking(String text, Lead lead) {
        if (mentionsDay(text) || mentionsTime(text) || mentionsVisit(text)) {
            return true;
        }
        return isYes(text) && lead != null && !blank(lead.getPreferredDay());
    }

    static boolean missingTimeOrVisit(Lead lead) {
        return lead == null || blank(lead.getPreferredTime()) || blank(lead.getVisitType());
    }

    static boolean readyToList(Lead lead) {
        return lead != null && !blank(lead.getPreferredDay()) && !blank(lead.getPreferredTime());
    }

    static String nextQuestion(Lead lead) {
        boolean needTime = lead == null || blank(lead.getPreferredTime());
        boolean needVisit = lead == null || blank(lead.getVisitType());
        if (needTime && needVisit) {
            return "What time would suit you best, and is this your first visit with us?";
        }
        if (needTime) {
            return "What time would suit you best?";
        }
        if (needVisit) {
            return "Is this your first visit with us?";
        }
        return "";
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
