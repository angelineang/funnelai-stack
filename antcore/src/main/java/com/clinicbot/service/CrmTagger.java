package com.clinicbot.service;

import com.clinicbot.util.Keywords;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Tags come only from the client list. VIP, Referral, BNI, Corporate, and Repeat need an explicit statement. */
@Component
public class CrmTagger {

    public static final List<String> ALLOWED = Collections.unmodifiableList(Arrays.asList(
            "Acne", "Pigmentation", "Melasma", "Rosacea", "Hair Loss", "Weight Loss", "Botox", "Filler",
            "Skin Booster", "Laser", "Wellness", "Women's Health", "Postpartum", "Repeat Customer", "VIP",
            "Referral", "BNI", "Corporate"));

    public Set<String> tags(String text, boolean existingCustomer) {
        Set<String> out = new LinkedHashSet<String>();
        if (existingCustomer) {
            out.add("Repeat Customer");
        }
        if (text == null) {
            return out;
        }
        String t = text.toLowerCase();
        if (Keywords.any(t, "acne", "jerawat", "pimple", "pimples")) out.add("Acne");
        if (Keywords.any(t, "pigmentation", "pigment", "freckles", "jeragat", "sun spots", "dark spots", "tompok",
                "uneven skin tone")) out.add("Pigmentation");
        if (Keywords.any(t, "melasma")) out.add("Melasma");
        if (Keywords.any(t, "rosacea")) out.add("Rosacea");
        if (Keywords.any(t, "hair loss", "hair fall", "rambut gugur", "botak", "bald", "balding", "thinning hair",
                "hair thinning", "alopecia")) out.add("Hair Loss");
        if (Keywords.any(t, "weight loss", "lose weight", "turun berat", "kurus", "obese", "obesity", "glp-1",
                "glp1")) out.add("Weight Loss");
        if (Keywords.any(t, "botox", "jaw slimming")) out.add("Botox");
        if (Keywords.any(t, "filler", "fillers", "juvederm", "restylane", "ellanse", "sculptra")) out.add("Filler");
        if (Keywords.any(t, "skin booster", "skin boosters", "rejuran", "profhilo", "skinvive", "nctf", "plinest",
                "cytocare", "luhilo", "salmon dna")) out.add("Skin Booster");
        if (Keywords.any(t, "laser", "ipl", "co2", "pico", "hair removal")) out.add("Laser");
        if (Keywords.any(t, "wellness", "nad", "nmn", "drip", "iv drip", "stem cell", "immune booster",
                "energy booster")) out.add("Wellness");
        if (Keywords.any(t, "pap smear", "hpv", "intimate", "vaginal", "incontinence", "femitone", "menopause",
                "pelvic floor", "faraj")) out.add("Women's Health");
        if (Keywords.any(t, "postpartum", "after giving birth", "lepas bersalin", "pantang")) out.add("Postpartum");
        if (Keywords.any(t, "existing customer", "came before", "pernah datang", "returning customer",
                "repeat customer")) out.add("Repeat Customer");
        if (Keywords.any(t, "vip")) out.add("VIP");
        if (Keywords.any(t, "referred", "referral", "recommended by", "my friend recommended",
                "kawan recommend")) out.add("Referral");
        if (Keywords.any(t, "bni")) {
            out.add("BNI");
            out.add("Referral");
        }
        if (Keywords.any(t, "corporate", "company package", "staff package", "syarikat")) out.add("Corporate");
        out.retainAll(ALLOWED);
        return out;
    }
}
