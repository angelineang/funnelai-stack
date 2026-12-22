package com.clinicbot.service;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * Sends one appointment reminder in the customer's chat during the 24 hours
 * before a confirmed slot. A failed send is left unmarked so the next run retries.
 */
@Service
public class BookingReminderService {

    private static final Logger log = LoggerFactory.getLogger(BookingReminderService.class);

    private final BookingRequestRepository bookingRequestRepository;
    private final TenantRepository tenantRepository;
    private final LeadRepository leadRepository;
    private final ChatLogRepository chatLogRepository;
    private final ConversationService conversationService;
    private final BookingAvailabilityService bookingAvailabilityService;
    private final LocaleService localeService;
    private final MetaWhatsAppService metaWhatsAppService;
    private final FacebookMessengerService facebookMessengerService;
    private final TelegramInboundService telegramInboundService;

    public BookingReminderService(BookingRequestRepository bookingRequestRepository,
                                  TenantRepository tenantRepository,
                                  LeadRepository leadRepository,
                                  ChatLogRepository chatLogRepository,
                                  ConversationService conversationService,
                                  BookingAvailabilityService bookingAvailabilityService,
                                  LocaleService localeService,
                                  MetaWhatsAppService metaWhatsAppService,
                                  FacebookMessengerService facebookMessengerService,
                                  TelegramInboundService telegramInboundService) {
        this.bookingRequestRepository = bookingRequestRepository;
        this.tenantRepository = tenantRepository;
        this.leadRepository = leadRepository;
        this.chatLogRepository = chatLogRepository;
        this.conversationService = conversationService;
        this.bookingAvailabilityService = bookingAvailabilityService;
        this.localeService = localeService;
        this.metaWhatsAppService = metaWhatsAppService;
        this.facebookMessengerService = facebookMessengerService;
        this.telegramInboundService = telegramInboundService;
    }

    @Scheduled(cron = "0 */15 * * * *")
    public void sendDueReminders() {
        try {
            sendDue(Instant.now());
        } catch (Exception ex) {
            log.error("Appointment reminder job failed", ex);
        }
    }

    public int sendDue(Instant now) {
        Instant until = now.plus(java.time.Duration.ofDays(7));
        List<BookingRequest> due = bookingRequestRepository
                .findByStatusAndRemindedAtIsNullAndSlotStartAfterAndSlotStartLessThanEqual(
                        BookingRequest.CONFIRMED, now, until);
        int sent = 0;
        for (int i = 0; i < due.size(); i++) {
            BookingRequest booking = due.get(i);
            Tenant tenant = booking.getTenantId() == null ? null
                    : tenantRepository.findById(booking.getTenantId()).orElse(null);
            int leadHours = tenant != null && tenant.getCalendarReminderHours() != null
                    && tenant.getCalendarReminderHours() > 0 ? tenant.getCalendarReminderHours() : 24;
            if (!BookingReminderPlanner.due(now, booking.getSlotStart(), booking.getRemindedAt(), leadHours)) {
                continue;
            }
            try {
                if (sendOne(booking)) {
                    sent++;
                }
            } catch (Exception ex) {
                log.warn("Appointment reminder skipped for booking {}: {}",
                        booking.getId(), ex.getMessage());
            }
        }
        return sent;
    }

    private boolean sendOne(BookingRequest booking) {
        if (booking.getTenantId() == null || booking.getWaUser() == null || booking.getWaUser().trim().isEmpty()) {
            return false;
        }
        Tenant tenant = tenantRepository.findById(booking.getTenantId()).orElse(null);
        if (tenant == null) {
            return false;
        }
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), booking.getWaUser()).orElse(null);
        String slot = bookingAvailabilityService.formatSlot(booking.getSlotStart());
        String template = localeService.msg("booking.reminder", tenant.getLocale());
        String text = BookingReminderPlanner.message(template, slot);
        deliver(tenant, lead, booking.getWaUser(), text);
        booking.setRemindedAt(Instant.now());
        bookingRequestRepository.save(booking);
        rememberChat(tenant, booking.getWaUser(), text);
        log.info("Appointment reminder sent tenant={} waUser={} slot={}",
                tenant.getCode(), booking.getWaUser(), slot);
        return true;
    }

    private void deliver(Tenant tenant, Lead lead, String waUser, String text) {
        String channel = ChannelRouting.resolve(lead, waUser);
        if (ChannelRouting.FACEBOOK.equals(channel)) {
            facebookMessengerService.sendEventUpdate(tenant, waUser, text);
            return;
        }
        if (ChannelRouting.INSTAGRAM.equals(channel)) {
            facebookMessengerService.sendToInstagram(tenant, waUser, text);
            return;
        }
        if (ChannelRouting.TELEGRAM.equals(channel)) {
            telegramInboundService.deliver(tenant, waUser, text);
            return;
        }
        if (ChannelRouting.WHATSAPP.equals(channel)) {
            metaWhatsAppService.sendText(conversationService.clinicPhoneNumberId(tenant), waUser, text);
            return;
        }
        throw new IllegalStateException("Reminder not sent: unknown channel for this customer.");
    }

    private void rememberChat(Tenant tenant, String waUser, String text) {
        try {
            ChatLog row = new ChatLog();
            row.setTenantId(tenant.getId());
            row.setWaUser(waUser);
            row.setQuestion("[reminder]");
            row.setAnswer(text);
            row.setEmotion("reminder");
            row.setCacheHit(false);
            row.setTokensUsed(0);
            chatLogRepository.save(row);
        } catch (Exception ex) {
            log.warn("Appointment reminder chat log skipped for {}: {}", waUser, ex.getMessage());
        }
    }
}
