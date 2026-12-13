package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LoyaltyStamp;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.LoyaltyStampRepository;
import com.clinicbot.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/** Stamp card on a customer record. A full card is redeemed by staff, then starts again. */
@Service
public class LoyaltyService {

    static final String DEFAULT_NAME = "Stamp card";
    static final int DEFAULT_GOAL = 10;
    static final String DEFAULT_REWARD = "a reward from the clinic";

    private final LeadRepository leadRepository;
    private final LoyaltyStampRepository loyaltyStampRepository;
    private final TenantRepository tenantRepository;
    private final ConversationService conversationService;

    public LoyaltyService(LeadRepository leadRepository,
                          LoyaltyStampRepository loyaltyStampRepository,
                          TenantRepository tenantRepository,
                          ConversationService conversationService) {
        this.leadRepository = leadRepository;
        this.loyaltyStampRepository = loyaltyStampRepository;
        this.tenantRepository = tenantRepository;
        this.conversationService = conversationService;
    }

    public Map<String, Object> program(Tenant tenant) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("name", cardName(tenant));
        out.put("goal", Integer.valueOf(goal(tenant)));
        out.put("reward", reward(tenant));
        return out;
    }

    @Transactional
    public Map<String, Object> saveProgram(Tenant tenant, String name, Integer goal, String rewardText) {
        if (name != null && !name.trim().isEmpty()) {
            String trimmed = name.trim();
            if (trimmed.length() > 64) {
                trimmed = trimmed.substring(0, 64);
            }
            tenant.setLoyaltyCardName(trimmed);
        }
        if (goal != null) {
            int value = goal.intValue();
            if (value < 2 || value > 24) {
                throw new IllegalArgumentException("Stamp goal must be from 2 to 24.");
            }
            tenant.setLoyaltyGoal(Integer.valueOf(value));
        }
        if (rewardText != null && !rewardText.trim().isEmpty()) {
            String trimmed = rewardText.trim();
            if (trimmed.length() > 160) {
                trimmed = trimmed.substring(0, 160);
            }
            tenant.setLoyaltyReward(trimmed);
        }
        tenantRepository.save(tenant);
        return program(tenant);
    }

    public Map<String, Object> card(Tenant tenant, Lead lead) {
        int stamps = stampsOf(lead);
        int goal = goal(tenant);
        Map<String, Object> out = program(tenant);
        out.put("stamps", Integer.valueOf(stamps));
        out.put("full", Boolean.valueOf(stamps >= goal));
        return out;
    }

    @Transactional
    public Map<String, Object> stamp(Tenant tenant, String waUser, boolean notify) {
        Lead lead = requireLead(tenant, waUser);
        int goal = goal(tenant);
        int next = addStamp(stampsOf(lead), goal);
        lead.setLoyaltyStamps(Integer.valueOf(next));
        leadRepository.save(lead);
        LoyaltyStamp event = new LoyaltyStamp();
        event.setTenantId(tenant.getId());
        event.setWaUser(lead.getWaUser());
        event.setStampsAfter(next);
        loyaltyStampRepository.save(event);
        String message = stampMessage(cardName(tenant), next, goal, reward(tenant));
        String notifyError = notify ? notifyCustomer(tenant, lead.getWaUser(), message) : "";
        Map<String, Object> out = card(tenant, lead);
        out.put("message", message);
        if (!notifyError.isEmpty()) {
            out.put("notifyError", notifyError);
        }
        return out;
    }

    @Transactional
    public Map<String, Object> redeem(Tenant tenant, String waUser, boolean notify) {
        Lead lead = requireLead(tenant, waUser);
        int goal = goal(tenant);
        if (stampsOf(lead) < goal) {
            throw new IllegalArgumentException("The card is not full yet.");
        }
        lead.setLoyaltyStamps(Integer.valueOf(0));
        leadRepository.save(lead);
        String message = cardName(tenant) + " reward used. The card starts again at 0/" + goal + ".";
        String notifyError = notify ? notifyCustomer(tenant, lead.getWaUser(), message) : "";
        Map<String, Object> out = card(tenant, lead);
        out.put("message", message);
        if (!notifyError.isEmpty()) {
            out.put("notifyError", notifyError);
        }
        return out;
    }

    static int addStamp(int current, int goal) {
        if (current >= goal) {
            throw new IllegalArgumentException("Card is full. Redeem the reward before another stamp.");
        }
        return current + 1;
    }

    static String stampMessage(String name, int stamps, int goal, String reward) {
        if (stamps >= goal) {
            return name + " is full (" + goal + "/" + goal + "). " + reward + " is ready.";
        }
        return name + ": " + stamps + " of " + goal + ".";
    }

    static String cardName(Tenant tenant) {
        if (tenant == null || tenant.getLoyaltyCardName() == null || tenant.getLoyaltyCardName().trim().isEmpty()) {
            return DEFAULT_NAME;
        }
        return tenant.getLoyaltyCardName().trim();
    }

    static int goal(Tenant tenant) {
        if (tenant == null || tenant.getLoyaltyGoal() == null) {
            return DEFAULT_GOAL;
        }
        int value = tenant.getLoyaltyGoal().intValue();
        if (value < 2 || value > 24) {
            return DEFAULT_GOAL;
        }
        return value;
    }

    static String reward(Tenant tenant) {
        if (tenant == null || tenant.getLoyaltyReward() == null || tenant.getLoyaltyReward().trim().isEmpty()) {
            return DEFAULT_REWARD;
        }
        return tenant.getLoyaltyReward().trim();
    }

    private static int stampsOf(Lead lead) {
        if (lead == null || lead.getLoyaltyStamps() == null) {
            return 0;
        }
        return Math.max(0, lead.getLoyaltyStamps().intValue());
    }

    private Lead requireLead(Tenant tenant, String waUser) {
        if (waUser == null || waUser.trim().isEmpty()) {
            throw new IllegalArgumentException("waUser is required");
        }
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), waUser.trim()).orElse(null);
        if (lead == null) {
            throw new IllegalArgumentException("Lead not found");
        }
        return lead;
    }

    private String notifyCustomer(Tenant tenant, String waUser, String message) {
        try {
            conversationService.staffReply(tenant, waUser, message);
            return "";
        } catch (RuntimeException ex) {
            return ex.getMessage() == null ? "Could not send the stamp message." : ex.getMessage();
        }
    }
}
