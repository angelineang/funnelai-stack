package com.clinicbot.config;

import com.clinicbot.domain.ExpertProfile;
import com.clinicbot.repository.ExpertProfileRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Preview-only sample experts so Human Marketplace is not empty before real
 * signups arrive. Idempotent: keyed on fixed sample emails, inserts only if
 * absent. Sample rows are labelled in the UI and hire() rejects them, so no
 * tenant can pay a deposit to a sample profile. No login: password hash is
 * an unusable marker, no phone/payout/KYC.
 */
@Component
public class MarketplaceSampleSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(MarketplaceSampleSeeder.class);

    private final ExpertProfileRepository experts;

    public MarketplaceSampleSeeder(ExpertProfileRepository experts) {
        this.experts = experts;
    }

    // email, name, headline, bio, categories, skills, languages, location, hourly RM, fixed RM
    private static final Object[][] SAMPLES = {
        {"sample+whatsapp-sales@antcore.ai", "Sample — Aina Rahman",
         "WhatsApp sales & follow-up specialist",
         "Sample profile. Sets up WhatsApp catalogues, broadcast lists and follow-up scripts that turn enquiries into bookings for clinics and retail.",
         "whatsapp-crm,consulting", "WhatsApp Business, follow-up scripts, broadcast campaigns, lead qualification",
         "en,ms", "Kuala Lumpur", 80L, 1200L},
        {"sample+meta-ads@antcore.ai", "Sample — Daniel Tan",
         "Meta ads specialist for local businesses",
         "Sample profile. Facebook and Instagram lead ads with click-to-WhatsApp funnels, creative testing and weekly reporting in plain language.",
         "ads-marketing,social-media", "Meta Ads Manager, lead ads, click-to-WhatsApp, retargeting",
         "en,zh", "Petaling Jaya", 120L, 1800L},
        {"sample+clinic-ops@antcore.ai", "Sample — Dr Mei Ling (ops)",
         "Clinic operations & booking consultant",
         "Sample profile. Appointment flow, no-show reduction, front-desk SOPs and package tracking for aesthetic and wellness clinics.",
         "consulting,whatsapp-crm", "Booking flow, no-show reduction, SOP, package tracking",
         "en,zh,ms", "Kuala Lumpur", 150L, 2500L},
        {"sample+copywriting@antcore.ai", "Sample — Sarah Lim",
         "BM / EN / ZH copywriter",
         "Sample profile. Ad copy, landing pages and WhatsApp scripts in Bahasa Malaysia, English and Chinese that sound local, not translated.",
         "copywriting,translation", "Ad copy, landing page copy, WhatsApp scripts, BM EN ZH",
         "en,ms,zh", "Penang", 70L, 900L},
        {"sample+social-content@antcore.ai", "Sample — Jason Wong",
         "Short-video & social content creator",
         "Sample profile. Reels and TikTok content plans, shooting scripts and captions for beauty, F&B and retail brands.",
         "video-content,social-media", "Reels, TikTok, content calendar, captions",
         "en,zh", "Johor Bahru", 90L, 1500L},
        {"sample+funnel@antcore.ai", "Sample — Priya Nair",
         "Funnel & landing page builder",
         "Sample profile. Offer pages, lead magnets and simple funnels that send qualified leads straight into WhatsApp.",
         "web-landing,ads-marketing", "Landing pages, lead magnets, funnel setup, analytics",
         "en,ms,ta", "Shah Alam", 110L, 2000L},
        {"sample+crm@antcore.ai", "Sample — Ahmad Zaki",
         "CRM & customer follow-up setup",
         "Sample profile. Tags, pipelines and reminder automations so no lead is forgotten after the first enquiry.",
         "whatsapp-crm,consulting", "CRM pipeline, tagging, reminders, reactivation campaigns",
         "ms,en", "Kuala Lumpur", 85L, 1300L},
        {"sample+beauty-marketing@antcore.ai", "Sample — Chloe Ng",
         "Beauty-industry marketing specialist",
         "Sample profile. First-trial offers, membership packages and review campaigns for salons, spas and aesthetic clinics.",
         "ads-marketing,copywriting,social-media", "First-trial offers, memberships, reviews, promo calendar",
         "en,zh,ms", "Penang", 100L, 1600L},
        {"sample+cook@antcore.ai", "Sample — Chef Amir Hassan",
         "Cook / chef & menu consultant",
         "Sample profile — for preview only. Cook / chef & menu consultant for Malaysian SMEs.",
         "fnb-cook,catering,cafe-restaurant", "Menu costing, kitchen SOP, halal workflow, staff training",
         "ms,en", "Kuala Lumpur", 90L, 1500L},
        {"sample+beauty@antcore.ai", "Sample — Grace Teoh",
         "Beauty & wellness therapist",
         "Sample profile — for preview only. Beauty & wellness therapist for Malaysian SMEs.",
         "beauty-wellness,clinic-health", "Facial treatment, body wellness, client consultation, package care",
         "en,zh,ms", "Petaling Jaya", 80L, 1200L},
        {"sample+cleaning@antcore.ai", "Sample — Siti Aminah",
         "Home & office cleaning specialist",
         "Sample profile — for preview only. Home & office cleaning specialist for Malaysian SMEs.",
         "home-cleaning,repair-maintenance", "Deep cleaning, move-in cleaning, office cleaning, checklist SOP",
         "ms,en", "Shah Alam", 50L, 600L},
        {"sample+tuition@antcore.ai", "Sample — Teacher Kevin Lau",
         "Education & tuition tutor",
         "Sample profile — for preview only. Education & tuition tutor for Malaysian SMEs.",
         "education-tuition,training-coaching", "SPM maths, primary tuition, online classes, progress reports",
         "en,zh,ms", "Kuala Lumpur", 60L, 800L},
        {"sample+fitness@antcore.ai", "Sample — Arjun Singh",
         "Fitness coach",
         "Sample profile — for preview only. Fitness coach for Malaysian SMEs.",
         "fitness,beauty-wellness", "Personal training, weight management, group classes, meal habits",
         "en,ms,ta", "Johor Bahru", 70L, 1000L},
        {"sample+accounting@antcore.ai", "Sample — Michelle Ong",
         "Accounting & tax consultant",
         "Sample profile — for preview only. Accounting & tax consultant for Malaysian SMEs.",
         "accounting-finance,consulting", "Bookkeeping, SST, payroll, monthly management accounts",
         "en,zh,ms", "Kuala Lumpur", 120L, 1800L},
        {"sample+events@antcore.ai", "Sample — Farah Nadia",
         "Events & wedding planner",
         "Sample profile — for preview only. Events & wedding planner for Malaysian SMEs.",
         "events-wedding,photography", "Wedding planning, corporate events, vendor coordination, emcee flow",
         "ms,en", "Putrajaya", 100L, 2500L},
        {"sample+photography@antcore.ai", "Sample — Ryan Cheong",
         "Photographer & videographer",
         "Sample profile — for preview only. Photographer & videographer for Malaysian SMEs.",
         "photography,video-content", "Product photos, event coverage, reels, drone shots",
         "en,zh", "Penang", 110L, 1600L},
        {"sample+retail@antcore.ai", "Sample — Nurul Izzah",
         "Retail & e-commerce specialist",
         "Sample profile — for preview only. Retail & e-commerce specialist for Malaysian SMEs.",
         "retail-ecommerce,ads-marketing", "Shopee/TikTok Shop setup, live selling, stock & promo planning",
         "ms,en", "Kuala Lumpur", 85L, 1400L},
        {"sample+repair@antcore.ai", "Sample — Kumar Raj",
         "Repair & maintenance technician",
         "Sample profile — for preview only. Repair & maintenance technician for Malaysian SMEs.",
         "repair-maintenance,home-cleaning", "Aircond service, plumbing, electrical, handyman jobs",
         "en,ms,ta", "Klang", 65L, 700L},
        {"sample+automotive@antcore.ai", "Sample — Jason Lim",
         "Automotive service advisor",
         "Sample profile — for preview only. Automotive service advisor for Malaysian SMEs.",
         "automotive,repair-maintenance", "Car servicing, diagnostics, fleet maintenance, workshop SOP",
         "en,zh,ms", "Subang Jaya", 75L, 1100L},
        {"sample+property@antcore.ai", "Sample — Vivian Chan",
         "Property & real estate consultant",
         "Sample profile — for preview only. Property & real estate consultant for Malaysian SMEs.",
         "property-real-estate,consulting", "Rental management, listing photos, tenant screening, viewing flow",
         "en,zh,ms", "Kuala Lumpur", 100L, 2000L},
        {"sample+legal@antcore.ai", "Sample — Advocate Priya Menon",
         "Legal consultant (SME contracts)",
         "Sample profile — for preview only. Legal consultant (SME contracts) for Malaysian SMEs.",
         "legal,consulting", "Business contracts, employment letters, tenancy agreements",
         "en,ms,ta", "Kuala Lumpur", 180L, 3000L},
        {"sample+hr@antcore.ai", "Sample — Daniel Lee",
         "HR & recruitment specialist",
         "Sample profile — for preview only. HR & recruitment specialist for Malaysian SMEs.",
         "hr-recruitment,consulting", "Hiring, payroll setup, staff handbook, performance reviews",
         "en,zh,ms", "Petaling Jaya", 110L, 1700L},
        {"sample+it@antcore.ai", "Sample — Hafiz Rahman",
         "IT & software developer",
         "Sample profile — for preview only. IT & software developer for Malaysian SMEs.",
         "it-software,web-landing", "POS setup, business systems, automation, website support",
         "ms,en", "Cyberjaya", 130L, 2500L},
        {"sample+logistics@antcore.ai", "Sample — Steven Goh",
         "Logistics & delivery coordinator",
         "Sample profile — for preview only. Logistics & delivery coordinator for Malaysian SMEs.",
         "logistics-delivery,retail-ecommerce", "Courier setup, warehouse flow, delivery routing, COD process",
         "en,zh,ms", "Shah Alam", 80L, 1300L},
        {"sample+renovation@antcore.ai", "Sample — Contractor Ben Tan",
         "Construction & renovation contractor",
         "Sample profile — for preview only. Construction & renovation contractor for Malaysian SMEs.",
         "construction-renovation,property-real-estate", "Shop renovation, office fit-out, defect rectification, costing",
         "en,zh,ms", "Kuala Lumpur", 120L, 5000L},
        {"sample+pet@antcore.ai", "Sample — Dr Sarah (pet care)",
         "Pet services specialist",
         "Sample profile — for preview only. Pet services specialist for Malaysian SMEs.",
         "pet-services,clinic-health", "Pet grooming, boarding care, basic health checks, owner updates",
         "en,ms", "Damansara", 70L, 900L},
    };

    @Override
    public void run(String... args) {
        int added = 0;
        for (Object[] row : SAMPLES) {
            String email = (String) row[0];
            if (experts.findByEmailIgnoreCase(email).isPresent()) continue;
            ExpertProfile e = new ExpertProfile();
            e.setEmail(email);
            e.setPasswordHash("!sample-no-login");
            e.setDisplayName((String) row[1]);
            e.setHeadline((String) row[2]);
            e.setBio((String) row[3]);
            e.setCategories((String) row[4]);
            e.setSkills((String) row[5]);
            e.setLanguages((String) row[6]);
            e.setLocation((String) row[7]);
            e.setRemote(true);
            e.setRateType("BOTH");
            e.setHourlyRateSen(Long.valueOf(((Long) row[8]).longValue() * 100L));
            e.setFixedRateSen(Long.valueOf(((Long) row[9]).longValue() * 100L));
            e.setAvailability(ExpertProfile.AVAILABLE);
            e.setSample(true);
            e.setStatus(ExpertProfile.APPROVED);
            e.setEmailVerified(true);
            e.setKycStatus(ExpertProfile.KYC_NOT_SUBMITTED);
            e.setApprovedAt(Instant.now());
            e.setApprovedBy("sample-seeder");
            experts.save(e);
            added++;
        }
        if (added > 0) log.info("Seeded {} sample marketplace experts (preview only)", added);
    }
}
