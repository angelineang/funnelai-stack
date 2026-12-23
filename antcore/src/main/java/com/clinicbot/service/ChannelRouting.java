package com.clinicbot.service;

import com.clinicbot.domain.Lead;

/**
 * One place decides which channel a reply goes out on.
 *
 * A Facebook PSID / Instagram IGSID is a long numeric id that looks like a
 * phone number, so "no channel recorded -> WhatsApp" silently sent Messenger
 * replies to WhatsApp (#131030 recipient not in allowed list). WhatsApp is
 * now chosen only when the lead is a WhatsApp lead, or when there is no
 * channel evidence at all AND the id is a plausible E.164 phone number
 * (7-15 digits; PSIDs/IGSIDs are longer). Unknown ids resolve to null and
 * callers must fail loudly instead of guessing WhatsApp.
 */
public final class ChannelRouting {

    public static final String FACEBOOK = "facebook";
    public static final String INSTAGRAM = "instagram";
    public static final String WHATSAPP = "whatsapp";
    public static final String TELEGRAM = "telegram";
    public static final String WEBSITE = "website";

    private ChannelRouting() {
    }

    /** Resolved channel, or null when unknown (never guess WhatsApp). */
    public static String resolve(Lead lead, String waUser) {
        String id = waUser == null ? "" : waUser.trim();
        if (id.startsWith("fb-comment:") || id.startsWith("fb-lead:")) {
            return FACEBOOK;
        }
        if (id.startsWith("ig-comment:")) {
            return INSTAGRAM;
        }
        if (id.startsWith("tg:")) {
            return TELEGRAM;
        }
        if (id.startsWith("web:")) {
            return WEBSITE;
        }
        if (com.clinicbot.util.WhatsAppIdentity.isBsuid(id)
                || (lead != null && lead.getWaBsuid() != null
                    && !lead.getWaBsuid().trim().isEmpty()
                    && "whatsapp".equals(normalize(lead.getChannel())))) {
            return WHATSAPP;
        }
        String channel = normalize(lead == null ? null : lead.getChannel());
        if (channel != null) {
            return channel;
        }
        String source = lead == null || lead.getReferralSource() == null
                ? "" : lead.getReferralSource().trim().toLowerCase();
        if (source.contains("instagram")) {
            return INSTAGRAM;
        }
        if (source.contains("facebook") || source.contains("messenger")) {
            return FACEBOOK;
        }
        if (source.contains("telegram")) {
            return TELEGRAM;
        }
        if (source.contains("website") || source.contains("widget")) {
            return WEBSITE;
        }
        if (source.contains("whatsapp")) {
            return WHATSAPP;
        }
        return isPhoneLike(id) ? WHATSAPP : null;
    }

    static String normalize(String channel) {
        if (channel == null) {
            return null;
        }
        String c = channel.trim().toLowerCase();
        if (c.isEmpty()) {
            return null;
        }
        if (c.equals("facebook") || c.equals("messenger") || c.equals("fb")) {
            return FACEBOOK;
        }
        if (c.equals("instagram") || c.equals("ig")) {
            return INSTAGRAM;
        }
        if (c.equals("whatsapp") || c.equals("wa")) {
            return WHATSAPP;
        }
        if (c.equals("telegram") || c.equals("tg")) {
            return TELEGRAM;
        }
        if (c.equals("website") || c.equals("web") || c.equals("widget")) {
            return WEBSITE;
        }
        return null;
    }

    /** E.164: optional +, 7-15 digits. A 16+ digit PSID/IGSID is not a phone. */
    public static boolean isPhoneLike(String id) {
        if (id == null) {
            return false;
        }
        String s = id.trim();
        if (s.startsWith("+")) {
            s = s.substring(1);
        }
        if (s.length() < 7 || s.length() > 15) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    public static boolean isWhatsApp(Lead lead, String waUser) {
        return WHATSAPP.equals(resolve(lead, waUser));
    }
}
