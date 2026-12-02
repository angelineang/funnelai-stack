package com.clinicbot.service;

import com.clinicbot.config.AppProperties;
import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PromoSchedule;
import com.clinicbot.domain.PromoScheduleMode;
import com.clinicbot.domain.PromoSend;
import com.clinicbot.domain.Promotion;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.PromoScheduleRepository;
import com.clinicbot.repository.PromoSendRepository;
import com.clinicbot.repository.PromotionRepository;
import com.clinicbot.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Stores promo schedules per company and pushes a due promotion on that company's clinic WhatsApp number.
 */
@Service
public class PromoScheduleService {

    private static final Logger log = LoggerFactory.getLogger(PromoScheduleService.class);

    private final PromoScheduleRepository promoScheduleRepository;
    private final PromoSendRepository promoSendRepository;
    private final PromotionRepository promotionRepository;
    private final LeadRepository leadRepository;
    private final TenantRepository tenantRepository;
    private final ChatLogRepository chatLogRepository;
    private final ConversationService conversationService;
    private final MetaWhatsAppService metaWhatsAppService;
    private final LocaleService localeService;
    private final MetaProperties metaProperties;
    private final AppProperties appProperties;

    public PromoScheduleService(PromoScheduleRepository promoScheduleRepository,
                                PromoSendRepository promoSendRepository,
                                PromotionRepository promotionRepository,
                                LeadRepository leadRepository,
                                TenantRepository tenantRepository,
                                ChatLogRepository chatLogRepository,
                                ConversationService conversationService,
                                MetaWhatsAppService metaWhatsAppService,
                                LocaleService localeService,
                                MetaProperties metaProperties,
                                AppProperties appProperties) {
        this.promoScheduleRepository = promoScheduleRepository;
        this.promoSendRepository = promoSendRepository;
        this.promotionRepository = promotionRepository;
        this.leadRepository = leadRepository;
        this.tenantRepository = tenantRepository;
        this.chatLogRepository = chatLogRepository;
        this.conversationService = conversationService;
        this.metaWhatsAppService = metaWhatsAppService;
        this.localeService = localeService;
        this.metaProperties = metaProperties;
        this.appProperties = appProperties;
    }

    public List<PromoSchedule> list(Tenant tenant) {
        return promoScheduleRepository.findByTenantIdOrderByCreatedAtDesc(tenant.getId());
    }

    @Transactional
    public PromoSchedule create(Tenant tenant, Long promotionId, PromoScheduleMode mode,
                                Integer dayOfMonth, Integer intervalDays, LocalDate runOn, boolean enabled) {
        PromoSchedule row = new PromoSchedule();
        row.setTenantId(tenant.getId());
        row.setCreatedAt(Instant.now());
        apply(row, tenant, promotionId, mode, dayOfMonth, intervalDays, runOn, enabled);
        return promoScheduleRepository.save(row);
    }

    @Transactional
    public PromoSchedule update(Tenant tenant, Long id, Long promotionId, PromoScheduleMode mode,
                                Integer dayOfMonth, Integer intervalDays, LocalDate runOn, Boolean enabled) {
        PromoSchedule row = promoScheduleRepository.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Schedule not found"));
        Long promoId = promotionId == null ? row.getPromotionId() : promotionId;
        PromoScheduleMode nextMode = mode == null ? row.getMode() : mode;
        Integer day = dayOfMonth == null && mode == null ? row.getDayOfMonth() : dayOfMonth;
        Integer interval = intervalDays == null && mode == null ? row.getIntervalDays() : intervalDays;
        LocalDate when = runOn == null && mode == null ? row.getRunOn() : runOn;
        boolean on = enabled == null ? row.isEnabled() : enabled.booleanValue();
        apply(row, tenant, promoId, nextMode, day, interval, when, on);
        return promoScheduleRepository.save(row);
    }

    @Transactional
    public void delete(Tenant tenant, Long id) {
        PromoSchedule row = promoScheduleRepository.findByIdAndTenantId(id, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Schedule not found"));
        promoSendRepository.deleteByScheduleIdAndTenantId(row.getId(), tenant.getId());
        promoScheduleRepository.delete(row);
    }

    /** Hourly. A missing Meta token is logged and skipped so the app keeps running. */
    @Scheduled(cron = "0 0 * * * *")
    public void pushDuePromotions() {
        try {
            if (!metaReady()) {
                return;
            }
            List<PromoSchedule> due = promoScheduleRepository.findByEnabledTrue();
            LocalDate today = LocalDate.now();
            for (int i = 0; i < due.size(); i++) {
                PromoSchedule schedule = due.get(i);
                try {
                    pushOne(schedule, today);
                } catch (Exception e) {
                    log.error("Promo schedule {} failed", schedule.getId(), e);
                }
            }
        } catch (Exception e) {
            log.error("Promo schedule job failed", e);
        }
    }

    private void pushOne(PromoSchedule schedule, LocalDate today) {
        if (schedule.getTenantId() == null || schedule.getMode() == null) {
            return;
        }
        Tenant tenant = tenantRepository.findById(schedule.getTenantId()).orElse(null);
        if (tenant == null) {
            return;
        }
        Promotion promo = promotionRepository
                .findByIdAndTenantId(schedule.getPromotionId(), tenant.getId())
                .orElse(null);
        if (promo == null || !promo.runsOn(today)) {
            return;
        }
        if (schedule.getMode() != PromoScheduleMode.INTEREST
                && !PromoPushPlanner.calendarDue(schedule.getMode(), schedule.getDayOfMonth(),
                schedule.getIntervalDays(), schedule.getRunOn(), today, null)) {
            return;
        }
        String phoneNumberId;
        try {
            phoneNumberId = conversationService.clinicPhoneNumberId(tenant);
        } catch (RuntimeException e) {
            log.warn("Promo schedule {} skipped for {}: {}", schedule.getId(), tenant.getCode(), e.getMessage());
            return;
        }
        String bookLine = localeService.msg("promo.push.book", tenant.getLocale());
        String text = PromoPushPlanner.message(promo.getTitle(), promo.getDetails(), bookLine);
        if (text.trim().isEmpty()) {
            return;
        }
        List<Lead> leads = leadRepository.findByTenantIdOrderByLastMessageAtDesc(tenant.getId());
        boolean sentAny = false;
        for (int i = 0; i < leads.size(); i++) {
            Lead lead = leads.get(i);
            if (lead.getTenantId() == null || !lead.getTenantId().equals(tenant.getId())) {
                continue;
            }
            Instant blocking = blockingSend(schedule, lead, today);
            if (!PromoPushPlanner.shouldSend(promo, schedule.getMode(), schedule.getDayOfMonth(),
                    schedule.getIntervalDays(), schedule.getRunOn(), schedule.isEnabled(),
                    lead, blocking, today)) {
                continue;
            }
            try {
                metaWhatsAppService.sendText(phoneNumberId, lead.getWaUser(), text);
            } catch (Exception e) {
                log.warn("Promo WhatsApp send skipped for {} on {}: {}",
                        lead.getWaUser(), tenant.getCode(), e.getMessage());
                continue;
            }
            try {
                remember(schedule, promo, lead);
                rememberChat(tenant, lead, text);
                sentAny = true;
            } catch (Exception e) {
                log.warn("Promo send to {} on {} was not recorded: {}",
                        lead.getWaUser(), tenant.getCode(), e.getMessage());
            }
        }
        if (sentAny) {
            schedule.setLastRunAt(Instant.now());
            schedule.setUpdatedAt(Instant.now());
            promoScheduleRepository.save(schedule);
        }
    }

    private Instant blockingSend(PromoSchedule schedule, Lead lead, LocalDate today) {
        if (lead.getId() == null) {
            return null;
        }
        List<PromoSend> prior = promoSendRepository.findByTenantIdAndPromotionIdAndLeadId(
                schedule.getTenantId(), schedule.getPromotionId(), lead.getId());
        for (int i = 0; i < prior.size(); i++) {
            PromoSend send = prior.get(i);
            if (PromoPushPlanner.alreadySentThisPeriod(schedule.getMode(), schedule.getIntervalDays(),
                    today, send.getLastSentAt())) {
                return send.getLastSentAt();
            }
        }
        return null;
    }

    private void remember(PromoSchedule schedule, Promotion promo, Lead lead) {
        PromoSend row = promoSendRepository.findByScheduleIdAndLeadId(schedule.getId(), lead.getId()).orElse(null);
        if (row == null) {
            row = new PromoSend();
            row.setTenantId(schedule.getTenantId());
            row.setScheduleId(schedule.getId());
            row.setPromotionId(promo.getId());
            row.setLeadId(lead.getId());
        }
        row.setLastSentAt(Instant.now());
        promoSendRepository.save(row);
    }

    private void rememberChat(Tenant tenant, Lead lead, String text) {
        try {
            ChatLog logRow = new ChatLog();
            logRow.setTenantId(tenant.getId());
            logRow.setWaUser(lead.getWaUser());
            logRow.setQuestion("[promo]");
            logRow.setAnswer(text);
            logRow.setEmotion("promo");
            logRow.setCacheHit(false);
            logRow.setTokensUsed(0);
            chatLogRepository.save(logRow);
        } catch (Exception e) {
            log.warn("Promo chat log skipped for {}: {}", lead.getWaUser(), e.getMessage());
        }
    }

    private boolean metaReady() {
        if (appProperties.getMockMeta().isEnabled()) {
            return true;
        }
        String token = metaProperties.getWhatsapp().getAccessToken();
        if (token == null || token.trim().isEmpty() || "changeme".equalsIgnoreCase(token.trim())) {
            log.warn("Promo WhatsApp push skipped: Meta access token is missing");
            return false;
        }
        return true;
    }

    private void apply(PromoSchedule row, Tenant tenant, Long promotionId, PromoScheduleMode mode,
                       Integer dayOfMonth, Integer intervalDays, LocalDate runOn, boolean enabled) {
        if (promotionId == null) {
            throw new IllegalArgumentException("Promotion is required");
        }
        if (mode == null) {
            throw new IllegalArgumentException("Mode must be monthly, every-n-days, once, or interest");
        }
        Promotion promo = promotionRepository.findByIdAndTenantId(promotionId, tenant.getId())
                .orElseThrow(() -> new IllegalArgumentException("Promotion not found"));
        if (mode == PromoScheduleMode.MONTHLY) {
            if (dayOfMonth == null || dayOfMonth.intValue() < 1 || dayOfMonth.intValue() > 31) {
                throw new IllegalArgumentException("Day of month must be 1 to 31");
            }
            row.setDayOfMonth(dayOfMonth);
            row.setIntervalDays(null);
            row.setRunOn(null);
        } else if (mode == PromoScheduleMode.EVERY_N_DAYS) {
            if (intervalDays == null || intervalDays.intValue() < 1 || intervalDays.intValue() > 366) {
                throw new IllegalArgumentException("Interval must be 1 to 366 days");
            }
            row.setDayOfMonth(null);
            row.setIntervalDays(intervalDays);
            row.setRunOn(null);
        } else if (mode == PromoScheduleMode.ONCE) {
            if (runOn == null) {
                throw new IllegalArgumentException("A send date is required");
            }
            row.setDayOfMonth(null);
            row.setIntervalDays(null);
            row.setRunOn(runOn);
        } else {
            row.setDayOfMonth(null);
            row.setIntervalDays(null);
            row.setRunOn(null);
        }
        row.setPromotionId(promo.getId());
        row.setMode(mode);
        row.setEnabled(enabled);
        row.setUpdatedAt(Instant.now());
    }
}
