package com.clinicbot.service;

import com.clinicbot.domain.*;
import com.clinicbot.repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class TenantService {

    private final TenantRepository tenantRepository;

    public TenantService(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    public Tenant requireByWhatsappTo(String toNumberOrPhoneNumberId) {
        Tenant byPhone = tenantRepository.findByWhatsappFrom(toNumberOrPhoneNumberId).orElse(null);
        if (byPhone != null) {
            return byPhone;
        }
        return tenantRepository.findByMetaPhoneNumberId(toNumberOrPhoneNumberId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown clinic WhatsApp number"));
    }

    public Tenant requireByCode(String code) {
        return tenantRepository.findByCode(code)
                .orElseThrow(() -> new IllegalArgumentException("Tenant not found: " + code));
    }

    @Transactional
    public Tenant createClinic(String code, String name, String whatsappFrom, String locale,
                               String billingEmail, String personaPrompt) {
        Tenant t = new Tenant();
        t.setCode(code);
        t.setName(name);
        t.setWhatsappFrom(whatsappFrom);
        t.setMetaPhoneNumberId(whatsappFrom);
        t.setLocale(locale == null ? "en" : locale);
        t.setBillingEmail(billingEmail);
        t.setPersonaPrompt(personaPrompt == null
                ? "You are a warm WhatsApp receptionist for this business. Be short and kind. Answer from the company notes."
                : personaPrompt);
        t.setKbIndex("kb-" + code);
        t.setQaIndex("qa-" + code);
        t.setLlmMode(LlmMode.PLATFORM);
        t.setLlmModeExplicit(true);
        t.setColony("sprout");
        t.setSubscriptionPlan(SubscriptionPlan.TRIAL);
        t.setSubscriptionStatus(SubscriptionStatus.TRIALING);
        t.setSubscriptionEndsAt(Instant.now().plus(14, ChronoUnit.DAYS));
        return tenantRepository.save(t);
    }

    @Transactional
    public Tenant save(Tenant tenant) {
        return tenantRepository.save(tenant);
    }
}
