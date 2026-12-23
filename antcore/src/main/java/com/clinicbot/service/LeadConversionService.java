package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import com.clinicbot.domain.LeadType;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.SocialPostRepository;
import com.clinicbot.util.Keywords;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class LeadConversionService {

    private final LeadRepository leadRepository;
    private final FunnelTrackingService funnelTrackingService;
    private final SocialPostRepository socialPostRepository;
    private final LeadQualifier leadQualifier;

    public LeadConversionService(LeadRepository leadRepository,
                                 FunnelTrackingService funnelTrackingService,
                                 SocialPostRepository socialPostRepository,
                                 LeadQualifier leadQualifier) {
        this.leadRepository = leadRepository;
        this.funnelTrackingService = funnelTrackingService;
        this.socialPostRepository = socialPostRepository;
        this.leadQualifier = leadQualifier;
    }

    @Transactional
    public Lead touchLead(Tenant tenant, String waUser, String question) {
        if (waUser == null || waUser.trim().isEmpty()) {
            throw new IllegalArgumentException("Sender identity is required");
        }
        waUser = waUser.trim();
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser).orElse(null);
        if (lead == null) {
            lead = new Lead();
            lead.setTenantId(tenant.getId());
            lead.setWaUser(waUser);
            if (com.clinicbot.util.PhoneNumbers.canonical(waUser) != null) {
                lead.setPhone(waUser);
            }
            lead.setStatus(LeadStatus.NEW);
            lead.setLeadType(LeadType.COLD);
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
            if (lead.getLeadType() == null || lead.getLeadType() == LeadType.COLD) {
                lead.setLeadType(LeadType.WARM);
            }
        }
        // Funnel BOOKING event = interest to book, not appointment confirmation.
        if (leadQualifier.wantsBooking(question) || looksBooking(question)) {
            lead.setStatus(LeadStatus.BOOKING_REQUESTED);
            if (question != null && !question.trim().isEmpty()) {
                String slot = question.trim();
                lead.setPreferredSlot(slot.length() > 120 ? slot.substring(0, 120) : slot);
            }
            funnelTrackingService.trackBooking(tenant, waUser, lead.getInterestTreatment(), tenant.getLocale());
            if (lead.getLeadType() != LeadType.URGENT) {
                lead.setLeadType(LeadType.HOT);
            }
        }
        String campaign = matchCampaign(tenant.getId(), question);
        if (campaign != null) {
            lead.setCampaign(campaign);
        }

        return leadRepository.save(lead);
    }

    public LeadQualifier qualifier() {
        return leadQualifier;
    }

    public boolean isHandover(Long tenantId, String waUser) {
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenantId, waUser).orElse(null);
        return lead != null && lead.isHandover();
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
        return Keywords.any(t, "price", "harga", "promo", "hydrafacial", "laser", "rawatan",
                "treatment", "berapa", "cost", "package", "pakej");
    }

    boolean looksBooking(String q) {
        return leadQualifier.wantsBooking(q);
    }

    private String guessTreatment(String q) {
        String t = q.toLowerCase();
        if (t.contains("hydra")) return "Hydrafacial";
        if (t.contains("pico")) return "Pico laser";
        if (t.contains("botox")) return "Botox";
        if (t.contains("rejuran")) return "Rejuran";
        return "General";
    }
}
