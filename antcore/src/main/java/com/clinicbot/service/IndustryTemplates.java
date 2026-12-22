package com.clinicbot.service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Industry template suggestions seeded by the onboarding wizard: a starter
 * knowledge note, an inactive promo draft and a persona suggestion.
 * Seeding never overwrites existing content (see OnboardingService) and the
 * knowledge text carries no invented prices or hours — it tells the bot what
 * to ask and to let the team confirm specifics.
 */
public final class IndustryTemplates {

    public static final class Template {
        public final String industry;
        public final String knowledgeTitle;
        public final String knowledgeContent;
        public final String promoTitle;
        public final String promoDetails;
        public final String persona;

        Template(String industry, String topics, String promoTitle, String promoDetails, String persona) {
            this.industry = industry;
            this.knowledgeTitle = "Getting started — " + IndustryCatalog.name(industry);
            this.knowledgeContent =
                    "Starter notes for this " + IndustryCatalog.name(industry) + " business. "
                    + "Replace or extend this with your real services, prices, opening hours and location in Train the bot.\n"
                    + "Customers commonly ask about: " + topics + ".\n"
                    + "Until the team adds the exact details, do not invent prices, availability or opening hours. "
                    + "Collect the customer's name, contact and what they need, then let the team confirm. "
                    + "A booking is only confirmed after the team confirms it — never promise a slot.";
            this.promoTitle = promoTitle;
            this.promoDetails = promoDetails;
            this.persona = persona;
        }
    }

    private static final Map<String, Template> ALL = new LinkedHashMap<String, Template>();

    static {
        add("beauty", "treatments, first-trial offers, prices, booking a session, aftercare",
                "First trial welcome offer",
                "Draft suggestion: welcome first-time customers with a first-trial price. Edit the price and terms, then activate.",
                "You are a warm, polished receptionist for a beauty and wellness business. Be short and kind, answer from the company notes, and help customers book. The team confirms every booking.");
        add("fnb", "menu, prices, opening hours, reservations, delivery, halal status, parking",
                "Weekday set lunch",
                "Draft suggestion: a weekday set lunch or happy-hour deal. Edit the price and terms, then activate.",
                "You are a friendly host for a restaurant. Be short and appetising, answer from the company notes, and help guests reserve. The team confirms every reservation.");
        add("healthcare", "treatments, doctor or dentist availability, prices, booking an appointment, insurance panels",
                "First consultation offer",
                "Draft suggestion: a first-consultation or screening offer. Edit the price and terms, then activate. No medical claims.",
                "You are a calm, caring receptionist for a healthcare practice. Be short and reassuring, answer from the company notes, never give medical advice, and help patients book. The team confirms every appointment.");
        add("education", "courses, fees, class schedules, trial classes, age groups, location",
                "Free trial class",
                "Draft suggestion: invite new students to a free or discounted trial class. Edit the terms, then activate.",
                "You are a helpful advisor for an education centre. Be short and encouraging, answer from the company notes, and help parents book a trial. The team confirms every booking.");
        add("realestate", "listings, prices, viewing appointments, locations, financing, agent contact",
                "New listing viewing day",
                "Draft suggestion: invite interested buyers to a viewing day for a featured listing. Edit the details, then activate.",
                "You are a professional property assistant. Be short and helpful, answer from the company notes, qualify budget and preferred area, and arrange viewings. The agent confirms every viewing.");
        add("ecommerce", "products, prices, delivery, returns, payment methods, stock, promotions",
                "Welcome discount code",
                "Draft suggestion: a welcome discount for first orders. Edit the code and terms, then activate.",
                "You are a helpful shopping assistant for an online store. Be short and clear, answer from the company notes, and help customers order. The team confirms orders and delivery.");
        add("automotive", "services, service packages, prices, booking a service slot, spare parts, warranty",
                "Service package offer",
                "Draft suggestion: a servicing or inspection package offer. Edit the price and terms, then activate.",
                "You are a helpful service advisor for an automotive workshop. Be short and clear, answer from the company notes, and help customers book a service. The team confirms every slot.");
        add("professional", "services, fees, consultation booking, documents needed, turnaround time",
                "Free first consultation",
                "Draft suggestion: offer a free first consultation. Edit the terms, then activate.",
                "You are a professional assistant for a services firm. Be short and precise, answer from the company notes, and help clients book a consultation. The team confirms every appointment.");
        add("law", "practice areas, consultation fees, booking a consultation, documents needed, confidentiality",
                "First consultation",
                "Draft suggestion: describe the first-consultation offer and fee. Edit the terms, then activate. No legal advice in chat.",
                "You are a discreet assistant for a law firm. Be short and professional, answer from the company notes, never give legal advice, and help clients book a consultation. The team confirms every appointment.");
        add("technology", "products, pricing plans, demos, onboarding, support hours, integrations",
                "Free demo session",
                "Draft suggestion: invite prospects to a free product demo. Edit the terms, then activate.",
                "You are a sharp product assistant for a technology company. Be short and clear, answer from the company notes, and help prospects book a demo. The team confirms every demo.");
        add("advertising", "services, packages, portfolio, quotation process, booking a discovery call",
                "Free marketing audit",
                "Draft suggestion: offer a free marketing audit or discovery call. Edit the terms, then activate.",
                "You are a creative, results-focused assistant for a marketing agency. Be short and energetic, answer from the company notes, and help prospects book a discovery call. The team confirms every call.");
        add("other", "services, prices, opening hours, location, booking or ordering",
                "Welcome offer",
                "Draft suggestion: a welcome offer for new customers. Edit the price and terms, then activate.",
                "You are a warm receptionist for this business. Be short and kind, answer from the company notes, and help customers book or order. The team confirms every booking.");
    }

    private IndustryTemplates() {
    }

    private static void add(String industry, String topics, String promoTitle, String promoDetails, String persona) {
        ALL.put(industry, new Template(industry, topics, promoTitle, promoDetails, persona));
    }

    public static Template forIndustry(String industry) {
        if (industry == null) {
            return ALL.get("other");
        }
        Template template = ALL.get(industry.trim().toLowerCase());
        return template == null ? ALL.get("other") : template;
    }
}
