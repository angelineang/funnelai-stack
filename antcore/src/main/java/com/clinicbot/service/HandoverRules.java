package com.clinicbot.service;

import com.clinicbot.util.Keywords;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Decides when a WhatsApp chat goes to a person instead of the bot. */
@Component
public class HandoverRules {

    public static final String EMERGENCY = "EMERGENCY";
    public static final String PREGNANCY = "PREGNANCY";
    public static final String COMPLICATION = "COMPLICATION";
    public static final String PRESCRIPTION = "PRESCRIPTION";
    public static final String COMPLEX_HISTORY = "COMPLEX_HISTORY";
    public static final String LEGAL = "LEGAL";
    public static final String REFUND = "REFUND";
    public static final String COMPLAINT = "COMPLAINT";
    public static final String PRICE_NEGOTIATION = "PRICE_NEGOTIATION";
    /** Cheap-LLM said HUMAN when no keyword rule matched. Uses the general customer message. */
    public static final String SEMANTIC = "SEMANTIC";

    private static final Set<String> MEDICAL = new HashSet<String>(Arrays.asList(
            EMERGENCY, PREGNANCY, COMPLICATION, PRESCRIPTION, COMPLEX_HISTORY));

    public boolean isMedical(String reason) {
        return reason != null && MEDICAL.contains(reason);
    }

    /** Returns a reason code, or null when the bot may answer. Checked in order of risk. */
    public String detect(String text, String emotion) {
        if (text == null) {
            return null;
        }
        String t = text.toLowerCase();
        if (Keywords.any(t, "emergency", "kecemasan", "can't breathe", "cannot breathe", "cant breathe",
                "hard to breathe", "sesak nafas", "susah bernafas", "fainted", "faint", "pengsan",
                "chest pain", "sakit dada", "unconscious", "severe pain", "sakit teruk", "anaphylaxis", "999",
                "呼吸困难", "胸痛")) {
            return EMERGENCY;
        }
        if (Keywords.any(t, "pregnant", "pregnancy", "mengandung", "hamil", "breastfeeding", "breastfeed",
                "menyusu", "menyusukan", "trying to conceive", "怀孕", "哺乳")) {
            return PREGNANCY;
        }
        if (Keywords.any(t, "complication", "komplikasi", "infection", "infected", "jangkitan", "pus", "nanah",
                "bleeding", "berdarah", "allergic", "allergy", "alahan", "reaction", "side effect", "side effects",
                "kesan sampingan", "still swollen", "bengkak", "blister", "melepuh", "过敏", "出血", "副作用")
                || afterTreatmentProblem(t)) {
            return COMPLICATION;
        }
        if (Keywords.any(t, "prescription", "preskripsi", "antibiotic", "antibiotics", "antibiotik", "dosage", "dose",
                "isotretinoin", "roaccutane", "accutane", "ozempic", "wegovy", "mounjaro", "saxenda",
                "metformin", "ubat apa", "boleh makan ubat", "which medicine", "what medicine", "处方")) {
            return PRESCRIPTION;
        }
        if (Keywords.any(t, "diabetes", "diabetic", "kencing manis", "heart disease", "heart problem", "sakit jantung",
                "cancer", "kanser", "chemotherapy", "autoimmune", "lupus", "epilepsy", "sawan", "blood thinner",
                "warfarin", "kidney failure", "hepatitis", "hiv", "medical history", "sejarah perubatan",
                "糖尿病", "心脏病")) {
            return COMPLEX_HISTORY;
        }
        if (Keywords.any(t, "lawyer", "peguam", "legal", "sue", "saman", "police", "polis", "court", "mahkamah",
                "tribunal", "律师")) {
            return LEGAL;
        }
        if (Keywords.any(t, "refund", "money back", "pulangkan duit", "bayar balik", "duit balik", "退款")) {
            return REFUND;
        }
        if ("angry".equals(emotion) || Keywords.any(t, "complaint", "complain", "aduan", "mengadu", "not happy",
                "unhappy", "tak puas hati", "scam", "投诉", "骗子")) {
            return COMPLAINT;
        }
        if (Keywords.any(t, "more discount", "extra discount", "discount lagi", "cheaper", "lower price",
                "best price", "can less", "boleh kurang", "kurang sikit", "murah sikit", "nego", "negotiate",
                "other clinic cheaper", "match the price", "便宜一点")) {
            return PRICE_NEGOTIATION;
        }
        return null;
    }

    private boolean afterTreatmentProblem(String t) {
        boolean after = Keywords.any(t, "after treatment", "after the treatment", "lepas treatment", "lepas rawatan",
                "selepas rawatan", "after laser", "after botox", "after filler", "after injection");
        return after && Keywords.any(t, "pain", "painful", "sakit", "swollen", "swelling", "red", "merah",
                "itchy", "gatal", "sensitive", "burn", "burning", "pedih");
    }
}
