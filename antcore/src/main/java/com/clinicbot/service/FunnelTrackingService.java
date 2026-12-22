package com.clinicbot.service;

import com.clinicbot.domain.FunnelEvent;
import com.clinicbot.domain.FunnelStep;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.FunnelEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class FunnelTrackingService {

    private final FunnelEventRepository funnelEventRepository;
    private final LocaleService localeService;

    public FunnelTrackingService(FunnelEventRepository funnelEventRepository, LocaleService localeService) {
        this.funnelEventRepository = funnelEventRepository;
        this.localeService = localeService;
    }

    @Transactional
    public void trackAware(Tenant tenant, String utmSource, String utmCampaign, String locale) {
        save(tenant.getId(), null, FunnelStep.AWARE, utmSource, utmCampaign, null, locale);
    }

    @Transactional
    public void trackEngage(Tenant tenant, String waUser, String utmSource, String utmCampaign, String locale) {
        save(tenant.getId(), waUser, FunnelStep.ENGAGE, utmSource, utmCampaign, null, locale);
    }

    @Transactional
    public void trackInterest(Tenant tenant, String waUser, String treatment, String locale) {
        save(tenant.getId(), waUser, FunnelStep.INTEREST, "whatsapp", null, treatment, locale);
    }

    @Transactional
    public void trackBooking(Tenant tenant, String waUser, String treatment, String locale) {
        save(tenant.getId(), waUser, FunnelStep.BOOKING, "whatsapp", null, treatment, locale);
    }

    @Transactional
    public void trackConverted(Tenant tenant, String waUser, String locale) {
        save(tenant.getId(), waUser, FunnelStep.CONVERTED, "whatsapp", null, null, locale);
    }

    public Map<String, Object> summary(Long tenantId, String locale) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        Map<String, Long> counts = new LinkedHashMap<String, Long>();
        for (FunnelStep step : FunnelStep.values()) {
            counts.put(step.name(), 0L);
        }
        // Counts are unique people, not raw events: one customer asking about
        // a treatment ten times is one person in the funnel. Anonymous
        // (no waUser) events each count once.
        List<Object[]> unique = funnelEventRepository.countUniquePeopleByStep(tenantId);
        if (unique != null) {
            for (Object[] row : unique) {
                if (row == null || row.length < 3 || row[0] == null) {
                    continue;
                }
                long people = row[1] instanceof Number ? ((Number) row[1]).longValue() : 0L;
                long anonymous = row[2] instanceof Number ? ((Number) row[2]).longValue() : 0L;
                counts.put(String.valueOf(row[0]), Long.valueOf(people + anonymous));
            }
        }
        out.put("counts", counts);
        Map<String, String> labels = new LinkedHashMap<String, String>();
        labels.put("AWARE", localeService.msg("funnel.step.aware", locale));
        labels.put("ENGAGE", localeService.msg("funnel.step.engage", locale));
        labels.put("INTEREST", localeService.msg("funnel.step.interest", locale));
        labels.put("BOOKING", localeService.msg("funnel.step.booking", locale));
        labels.put("CONVERTED", localeService.msg("funnel.step.converted", locale));
        out.put("labels", labels);

        long engage = counts.get("ENGAGE") == null ? 0L : counts.get("ENGAGE");
        long converted = counts.get("CONVERTED") == null ? 0L : counts.get("CONVERTED");
        double rate = engage == 0 ? 0.0d : (converted * 100.0d / engage);
        out.put("conversionRatePercent", Math.round(rate * 100.0d) / 100.0d);
        return out;
    }

    private void save(Long tenantId, String waUser, FunnelStep step,
                      String utmSource, String utmCampaign, String treatment, String locale) {
        FunnelEvent e = new FunnelEvent();
        e.setTenantId(tenantId);
        e.setWaUser(waUser);
        e.setStep(step);
        e.setUtmSource(utmSource);
        e.setUtmCampaign(utmCampaign);
        e.setTreatment(treatment);
        e.setLocale(locale == null ? "en" : locale);
        funnelEventRepository.save(e);
    }
}
