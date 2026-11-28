package com.clinicbot.service;

import com.clinicbot.domain.LeadType;
import com.clinicbot.util.Keywords;
import org.springframework.stereotype.Component;

/** Cold = just asking, Warm = interested, Hot = ready to book, Urgent = medical concern for a person now. */
@Component
public class LeadQualifier {

    public LeadType classify(String text, boolean medicalHandover) {
        if (medicalHandover) {
            return LeadType.URGENT;
        }
        if (wantsBooking(text)) {
            return LeadType.HOT;
        }
        if (isInterested(text)) {
            return LeadType.WARM;
        }
        return LeadType.COLD;
    }

    public boolean wantsBooking(String text) {
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase();
        return Keywords.any(t, "book", "booking", "appointment", "appt", "reserve", "tempah", "tempahan",
                "temujanji", "slot", "nak datang", "can i come", "bila boleh datang", "jumpa doktor",
                "see the doctor", "see doctor");
    }

    private boolean isInterested(String text) {
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase();
        return Keywords.any(t, "price", "prices", "harga", "berapa", "how much", "cost", "promo", "promotion",
                "trial", "package", "pakej", "interested", "berminat", "nak buat", "want to do", "want to try",
                "suitable", "sesuai", "how many sessions", "berapa sesi", "recommend", "which treatment");
    }
}
