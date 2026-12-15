package com.clinicbot.service.impl;

import com.clinicbot.domain.Tenant;
import com.clinicbot.service.CompanyVoiceService;
import com.clinicbot.service.IndustryCatalog;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class CompanyVoiceServiceImpl implements CompanyVoiceService {

    @Override
    public String role(Tenant tenant) {
        String name = tenant == null || tenant.getName() == null || tenant.getName().trim().isEmpty()
                ? "this business" : tenant.getName().trim();
        String industry = industryLabel(tenant);
        if (industry.isEmpty()) {
            return "You are the WhatsApp receptionist for " + name + ".";
        }
        return "You are the WhatsApp receptionist for " + name + ". Industry: " + industry + ".";
    }

    /** Display name from the catalog when the id is known. Any other saved text is used as written. */
    private static String industryLabel(Tenant tenant) {
        if (tenant == null) {
            return "";
        }
        String stored = tenant.getIndustryTemplate();
        if (stored == null || stored.trim().isEmpty()) {
            return "";
        }
        String known = IndustryCatalog.name(stored);
        if (known != null && !known.trim().isEmpty()) {
            return known.trim();
        }
        return stored.trim();
    }

    @Override
    public String industryGuard() {
        return "Answer only as this company. Use its notes. Do not assume a different trade, and do not invent a price or a booking time.";
    }

    @Override
    public String tone(String emotion) {
        String e = emotion == null ? "neutral" : emotion.trim().toLowerCase(Locale.ROOT);
        if ("angry".equals(e)) {
            return "\nTone: short and calm. Apologize once. No sales pitch and no extra product suggestion. "
                    + "Ask one question so the team can follow up. Do not promise a result the notes do not support.";
        }
        if ("frustrated".equals(e)) {
            return "\nTone: be patient. Offer one option. Acknowledge the wait or the repeat problem. "
                    + "Do not invent a price.";
        }
        if ("sad".equals(e) || "insecure".equals(e)) {
            return "\nTone: very warm, sweet, and comforting. Acknowledge their feelings first with kindness. "
                    + "Give gentle confidence that the team can help. "
                    + "Do not dismiss them or joke. Soften worry. "
                    + "Keep 2-4 short WhatsApp lines and invite one gentle next step.";
        }
        if ("anxious".equals(e)) {
            return "\nTone: calm, warm, and reassuring. Soften worry. "
                    + "Do not scare them. Keep it short and invite one gentle question.";
        }
        if ("excited".equals(e)) {
            return "\nTone: match their excitement — upbeat, encouraging, and clear. "
                    + "Affirm they are on a good track. Offer one easy next step (book, consult, or send options). "
                    + "Do not invent a price or oversell; keep 2-4 short WhatsApp lines.";
        }
        if ("disinterested".equals(e) || "neutral".equals(e)) {
            return "\nTone: warm and friendly soft push. Keep it light — no hard sell. "
                    + "Share one helpful benefit or popular option from CONTEXT, then invite a low-friction next step "
                    + "(e.g. ask what they need, or offer a booking). "
                    + "Quote prices from CONTEXT only when asked; do not invent a price or discount.";
        }
        return "\nTone: warm and friendly. Sound welcoming. Quote prices from CONTEXT only when asked; "
                + "do not invent a price or discount.";
    }
}
