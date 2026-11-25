package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.SocialPostRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class LeadConversionService {

    private final LeadRepository leadRepository;
    private final FunnelTrackingService funnelTrackingService;
    private final SocialPostRepository socialPostRepository;

    public LeadConversionService(LeadRepository leadRepository,
                                 FunnelTrackingService funnelTrackingService,
                                 SocialPostRepository socialPostRepository) {
        this.leadRepository = leadRepository;
        this.funnelTrackingService = funnelTrackingService;
        this.socialPostRepository = socialPostRepository;
    }

    @Transactional
    public Lead touchLead(Tenant tenant, String waUser, String question) {
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        if (lead == null) {
            lead = new Lead();
            lead.setTenantId(tenant.getId());
            lead.setWaUser(waUser);
            lead.setPhone(waUser);
            lead.setStatus(LeadStatus.NEW);
            funnelTrackingService.trackEngage(tenant, waUser, null, null, tenant.getLocale());
        } else {
            if (lead.getStatus() == LeadStatus.NEW) {
                lead.setStatus(LeadStatus.ENGAGED);
            }
        }
        lead.setLastMessageAt(Instant.now());

        if (looksInterested(question)) {
            lead.setStatus(LeadStatus.INTERESTED);
            lead.setInterestTreatment(guessTreatment(question));
            funnelTrackingService.trackInterest(tenant, waUser, lead.getInterestTreatment(), tenant.getLocale());
        }
        if (looksBooking(question)) {
            lead.setStatus(LeadStatus.BOOKING_REQUESTED);
            if (question != null && !question.trim().isEmpty()) {
                String slot = question.trim();
                lead.setPreferredSlot(slot.length() > 120 ? slot.substring(0, 120) : slot);
            }
            funnelTrackingService.trackBooking(tenant, waUser, lead.getInterestTreatment(), tenant.getLocale());
        }
        String campaign = matchCampaign(tenant.getId(), question);
        if (campaign != null) {
            lead.setCampaign(campaign);
        }

        return leadRepository.save(lead);
    }

    @Transactional
    public Lead markConverted(Long tenantId, String waUser) {
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenantId, waUser)
                .orElseThrow(() -> new IllegalArgumentException("Lead not found"));
        lead.setStatus(LeadStatus.CONVERTED);
        lead.setConverted(true);
        return leadRepository.save(lead);
    }

    private String matchCampaign(Long tenantId, String question) {
        if (question == null) {
            return null;
        }
        String text = question.toLowerCase();
        for (SocialPost post : socialPostRepository.findByTenantIdOrderByCreatedAtDesc(tenantId)) {
            String campaign = post.getUtmCampaign();
            if (campaign != null && campaign.length() > 0 && text.contains(campaign.toLowerCase())) {
                return campaign;
            }
        }
        return null;
    }

    private boolean looksInterested(String q) {
        if (q == null) return false;
        String t = q.toLowerCase();
        return t.contains("price") || t.contains("harga") || t.contains("promo")
                || t.contains("hydrafacial") || t.contains("laser") || t.contains("rawatan")
                || t.contains("treatment") || t.contains("berapa");
    }

    private boolean looksBooking(String q) {
        if (q == null) return false;
        String t = q.toLowerCase();
        return t.contains("book") || t.contains("tempah") || t.contains("appointment")
                || t.contains("slot") || t.contains("available") || t.contains("bila boleh");
    }

    private String guessTreatment(String q) {
        String t = q.toLowerCase();
        if (t.contains("hydra")) return "Hydrafacial";
        if (t.contains("pico")) return "Pico laser";
        if (t.contains("botox")) return "Botox";
        return "General";
    }
}
