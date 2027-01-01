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
