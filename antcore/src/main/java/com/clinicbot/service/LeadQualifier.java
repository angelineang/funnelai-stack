package com.clinicbot.service;

import com.clinicbot.domain.LeadType;
import com.clinicbot.util.Keywords;
import org.springframework.stereotype.Component;

/** Cold = just asking, Warm = interested, Hot = ready to book, Urgent = medical concern for a person now. */
@Component
public class LeadQualifier {

    /**
     * Appointment wording. Latin phrases are whole words, so "book" does not match
     * "facebook" or "bookmark". Chinese has no spaces and matches inside the message.
     */
    private static final String[] BOOKING_PHRASES = {
            "book", "booking", "appointment", "appt", "reserve", "slot",
            "make an appointment", "make a booking", "want an appointment", "want to book",
            "want to make an appointment", "schedule a visit", "schedule an appointment",
            "schedule a consultation", "set up a time", "set up an appointment",
            "arrange a time", "arrange an appointment",
            "reserve a slot", "book a slot",
            "see the doctor", "see doctor", "come in for a treatment",
            "can i come",
            // Consultation interest — same intake as booking (name + contact validated).
            // Avoid bare "consultation" so "Is consultation free?" does not start intake.
            "want a consultation", "want consultation", "book a consultation",
            "interested in a consultation", "interested in consultation",
            "come for consultation", "come for a consultation", "for a consultation",
            "need a consultation", "need consultation", "get a consultation",
            "tempah", "tempahan", "temujanji",
            "nak datang", "bila boleh datang", "jumpa doktor", "nak jumpa doktor",
            "nak buat appointment", "nak booking", "boleh book",
            "nak consult", "mahu consult", "buat konsultasi", "nak konsultasi",
            "预约", "預約",
            "挂号", "掛號", "挂个号", "掛個號", "排号", "排號",
            "看诊", "看診", "看医生", "看醫生", "看病", "约医生", "約醫生",
            "约诊", "約診", "约个诊", "約個診", "面诊", "面診", "复诊", "複診",
            "约时间", "約時間", "约時間", "約时间",
            "约个时间", "約個時間", "约個時間", "約个时间",
            "想预约", "我要预约", "帮我预约",
            "想預約", "我要預約", "幫我預約",
            "想咨询", "想諮詢", "要咨询", "要諮詢", "咨询一下", "諮詢一下", "我想咨询", "我想諮詢",
            "订位", "訂位", "订个位", "訂個位",
            "排队", "排隊", "排个队", "排個隊"
    };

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
        return Keywords.any(text.toLowerCase(), BOOKING_PHRASES);
    }

    public boolean isInterested(String text) {
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase();
        return Keywords.any(t, "price", "prices", "harga", "berapa", "how much", "cost", "promo", "promotion",
                "trial", "package", "pakej", "interested", "berminat", "nak buat", "want to do", "want to try",
                "suitable", "sesuai", "how many sessions", "berapa sesi", "recommend", "which treatment");
    }
}
