package com.clinicbot.service;

import com.clinicbot.config.MetaProperties;
import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.Tenant;
import com.clinicbot.domain.WaTemplate;
import com.clinicbot.repository.BookingRequestRepository;
import com.clinicbot.repository.ChatLogRepository;
import com.clinicbot.repository.LeadRepository;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.repository.WaTemplateRepository;
import com.clinicbot.util.PhoneNumbers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Sends one appointment reminder in the customer's chat during the 24 hours
 * before a confirmed slot.
 *
 * Delivery honesty (2026-12-23 bug: team confirmed 3:10am, 3:15am reminder
 * bubble showed but WhatsApp never received it): the reminder bubble always
 * carries a delivery status. Free-form WhatsApp text is only sent inside
 * the 24h customer-service window; outside it an APPROVED UTILITY template
 * is used, and when none exists the bubble says "Not delivered" with the
 * exact reason instead of pretending. Mock Meta, invalid phone numbers and
 * Meta rejections likewise land on the bubble, the booking stays unmarked
 * so the job retries, and the same bubble is updated (never duplicated).
 * Async delivery webhooks update the bubble by wamid (see
 * WhatsAppInboundService.handleStatuses).
 */
@Service
public class BookingReminderService {

    private static final Logger log = LoggerFactory.getLogger(BookingReminderService.class);
    static final Duration SERVICE_WINDOW = Duration.ofHours(24);
    static final String MOCK_REASON =
            "Mock Meta is enabled on the server (APP_MOCK_META=true); reminder was not delivered.";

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
    private final WaTemplateRepository waTemplateRepository;
    private final MetaProperties metaProperties;
    private final CampaignService campaignService;

    public BookingReminderService(BookingRequestRepository bookingRequestRepository,
                                  TenantRepository tenantRepository,
                                  LeadRepository leadRepository,
                                  ChatLogRepository chatLogRepository,
                                  ConversationService conversationService,
                                  BookingAvailabilityService bookingAvailabilityService,
                                  LocaleService localeService,
                                  MetaWhatsAppService metaWhatsAppService,
                                  FacebookMessengerService facebookMessengerService,
                                  TelegramInboundService telegramInboundService,
                                  WaTemplateRepository waTemplateRepository,
                                  MetaProperties metaProperties,
                                  CampaignService campaignService) {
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
        this.waTemplateRepository = waTemplateRepository;
        this.metaProperties = metaProperties;
        this.campaignService = campaignService;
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
                if (sendOne(booking, now)) {
                    sent++;
                }
            } catch (Exception ex) {
                log.warn("Appointment reminder skipped for booking {}: {}",
                        booking.getId(), ex.getMessage());
            }
        }
        return sent;
    }

    boolean sendOne(BookingRequest booking, Instant now) {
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
        Outcome outcome = deliver(tenant, lead, booking.getWaUser(), text, slot, now);
        rememberChat(tenant, booking.getWaUser(), text, outcome);
        if (!outcome.delivered()) {
            // Leave remindedAt unset: the next run retries and updates the
            // same bubble. The bubble already shows why it did not arrive.
            log.warn("Appointment reminder NOT delivered tenant={} waUser={} slot={} status={} reason={}",
                    tenant.getCode(), booking.getWaUser(), slot, outcome.status, outcome.error);
            return false;
        }
        booking.setRemindedAt(now);
        bookingRequestRepository.save(booking);
        log.info("Appointment reminder sent tenant={} waUser={} slot={} via={}",
                tenant.getCode(), booking.getWaUser(), slot, outcome.via);
        return true;
    }

    /**
     * Manual retry from the Not-delivered bubble. Re-runs the same
     * window/template logic; throws with the reason when it still fails so
     * the portal can show it, after updating the bubble.
     */
    public ChatLog retryReminder(Tenant tenant, ChatLog row) {
        Lead lead = leadRepository.findByTenantIdAndWaUser(tenant.getId(), row.getWaUser()).orElse(null);
        BookingRequest booking = bookingRequestRepository
                .findFirstByTenantIdAndWaUserOrderByCreatedAtDesc(tenant.getId(), row.getWaUser())
                .orElse(null);
        String slot = booking != null && booking.getSlotStart() != null
                ? bookingAvailabilityService.formatSlot(booking.getSlotStart()) : "";
        String text = row.getAnswer() == null ? "" : row.getAnswer().trim();
        Outcome outcome = deliver(tenant, lead, row.getWaUser(), text, slot, Instant.now());
        row.setDeliveryStatus(outcome.status);
        row.setDeliveryError(MetaWhatsAppService.ownerDeliveryError(outcome.error));
        if (outcome.externalId != null && !"mock".equals(outcome.externalId)) {
            row.setOutboundExternalId(outcome.externalId);
        }
        ChatLog saved = chatLogRepository.save(row);
        if (!outcome.delivered()) {
            throw new IllegalStateException(outcome.error == null
                    ? "Reminder was not delivered." : outcome.error);
        }
        if (booking != null && BookingRequest.CONFIRMED.equals(booking.getStatus())
                && booking.getRemindedAt() == null) {
            booking.setRemindedAt(Instant.now());
            bookingRequestRepository.save(booking);
        }
        return saved;
    }

    Outcome deliver(Tenant tenant, Lead lead, String waUser, String text, String slot, Instant now) {
        String channel = ChannelRouting.resolve(lead, waUser);
        try {
            if (ChannelRouting.FACEBOOK.equals(channel)) {
                return Outcome.sent(facebookMessengerService.sendEventUpdate(tenant, waUser, text), "facebook");
            }
            if (ChannelRouting.INSTAGRAM.equals(channel)) {
                return Outcome.sent(facebookMessengerService.sendToInstagram(tenant, waUser, text), "instagram");
            }
            if (ChannelRouting.TELEGRAM.equals(channel)) {
                telegramInboundService.deliver(tenant, waUser, text);
                return Outcome.sent(null, "telegram");
            }
            if (ChannelRouting.WEBSITE.equals(channel)) {
                // Stored bubble is what the widget polls back to the visitor.
                return Outcome.sent("web", "website");
            }
            if (ChannelRouting.WHATSAPP.equals(channel)) {
                return deliverWhatsApp(tenant, lead, waUser, text, slot, now);
            }
            return Outcome.failed("Reminder not sent: unknown channel for this customer. "
                    + "Reconnect the channel or message them in Meta Business Suite.");
        } catch (RuntimeException ex) {
            return Outcome.failed(ex.getMessage() == null ? "Reminder send failed." : ex.getMessage());
        }
    }

    private Outcome deliverWhatsApp(Tenant tenant, Lead lead, String waUser,
                                    String text, String slot, Instant now) {
        String recipient = PhoneNumbers.canonical(waUser);
        if (recipient == null) {
            recipient = lead == null ? null : PhoneNumbers.canonical(lead.getPhone());
        }
        if (recipient == null) {
            return Outcome.failed("Reminder not sent: \"" + waUser + "\" is not a valid WhatsApp "
                    + "number (needs country code, e.g. 60123456789). Fix the customer's phone, then retry.");
        }
        String phoneNumberId = conversationService.clinicPhoneNumberId(tenant);
        if (insideServiceWindow(tenant, waUser, now)) {
            String wamid = metaWhatsAppService.sendText(phoneNumberId, recipient, text);
            return "mock".equals(wamid) ? Outcome.mock() : Outcome.sent(wamid, "whatsapp-text");
        }
        // Outside the 24h window Meta only delivers approved templates.
        WaTemplate template = approvedReminderTemplate(tenant);
        if (template == null) {
            // Self-heal: sync/submit the reminder template instead of asking
            // staff to create it by hand, then recheck for an approved one.
            CampaignService.ReminderTemplateResult ensured =
                    campaignService.ensureReminderTemplate(tenant, reminderTemplateName());
            template = ensured.approved() ? ensured.template : approvedReminderTemplate(tenant);
            if (template == null) {
                return Outcome.failed("Outside the 24h WhatsApp window (customer has not messaged "
                        + "in 24h) and no approved reminder template exists yet: "
                        + ensured.message + " Free-form text cannot be delivered now; "
                        + "this retries automatically.");
            }
        }
        List<String> variables = templateVariables(template, lead, slot);
        String wamid = metaWhatsAppService.sendTemplate(phoneNumberId, recipient,
                template.getName(), template.getLanguage(), variables);
        return wamid != null && wamid.startsWith("mock.") ? Outcome.mock()
                : Outcome.sent(wamid, "whatsapp-template:" + template.getName());
    }

    /**
     * True when the customer sent a real message within 24h. Staff/bot/promo
     * rows do not open the window, and neither does lead.lastMessageAt
     * (outbound replies bump it too).
     */
    boolean insideServiceWindow(Tenant tenant, String waUser, Instant now) {
        List<ChatLog> page = chatLogRepository.findByTenantIdAndWaUserOrderByIdDesc(
                tenant.getId(), waUser, PageRequest.of(0, 50));
        for (ChatLog row : page) {
            String question = row.getQuestion() == null ? "" : row.getQuestion().trim();
            if (question.isEmpty() || "[staff]".equals(question) || "[promo]".equals(question)
                    || "[reminder]".equals(question)) {
                continue;
            }
            Instant at = row.getCreatedAt();
            return at != null && !at.isBefore(now.minus(SERVICE_WINDOW));
        }
        return false;
    }

    /** Approved reminder template: configured name first, else any approved *reminder*. */
    WaTemplate approvedReminderTemplate(Tenant tenant) {
        List<WaTemplate> templates = waTemplateRepository.findByTenantIdOrderByNameAsc(tenant.getId());
        WaTemplate fallback = null;
        for (WaTemplate template : templates) {
            if (!WaTemplate.APPROVED.equalsIgnoreCase(String.valueOf(template.getStatus()))) {
                continue;
            }
            if (reminderTemplateName().equalsIgnoreCase(String.valueOf(template.getName()))) {
                return template;
            }
            String name = String.valueOf(template.getName()).toLowerCase();
            if (name.contains("reminder")
                    && (fallback == null || "UTILITY".equalsIgnoreCase(String.valueOf(template.getCategory())))) {
                fallback = template;
            }
        }
        return fallback;
    }

    String reminderTemplateName() {
        String name = metaProperties.getWhatsapp().getReminderTemplateName();
        return name == null || name.trim().isEmpty() ? "appointment_reminder" : name.trim();
    }

    /** {{1}} = slot; with 2+ variables {{1}} = customer name, {{2}} = slot. */
    static List<String> templateVariables(WaTemplate template, Lead lead, String slot) {
        int count = WaTemplate.countVariables(template.getBodyText());
        List<String> variables = new ArrayList<String>();
        if (count <= 0) {
            return variables;
        }
        if (count == 1) {
            variables.add(slot == null ? "" : slot);
            return variables;
        }
        String name = lead != null && lead.getName() != null && !lead.getName().trim().isEmpty()
                ? lead.getName().trim() : "there";
        variables.add(name);
        variables.add(slot == null ? "" : slot);
        while (variables.size() < count) {
            variables.add(slot == null ? "" : slot);
        }
        return variables;
    }

    /** Upsert the reminder bubble so retries update one row, never duplicate. */
    private void rememberChat(Tenant tenant, String waUser, String text, Outcome outcome) {
        try {
            ChatLog row = chatLogRepository
                    .findFirstByTenantIdAndWaUserAndQuestionAndAnswerOrderByIdDesc(
                            tenant.getId(), waUser, "[reminder]", text)
                    .orElse(null);
            if (row == null) {
                row = new ChatLog();
                row.setTenantId(tenant.getId());
                row.setWaUser(waUser);
                row.setQuestion("[reminder]");
                row.setAnswer(text);
                row.setEmotion("reminder");
                row.setCacheHit(false);
                row.setTokensUsed(0);
            }
            row.setDeliveryStatus(outcome.status);
            row.setDeliveryError(MetaWhatsAppService.ownerDeliveryError(outcome.error));
            if (outcome.externalId != null && !"mock".equals(outcome.externalId)
                    && !outcome.externalId.startsWith("mock.")) {
                row.setOutboundExternalId(outcome.externalId);
            }
            chatLogRepository.save(row);
        } catch (Exception ex) {
            log.warn("Appointment reminder chat log skipped for {}: {}", waUser, ex.getMessage());
        }
    }

    static class Outcome {
        final String status;      // sent / failed / mock
        final String error;       // reason shown on the bubble, null when sent
        final String externalId;  // wamid / mid when Meta accepted it
        final String via;

        private Outcome(String status, String error, String externalId, String via) {
            this.status = status;
            this.error = error;
            this.externalId = externalId;
            this.via = via;
        }

        static Outcome sent(String externalId, String via) {
            return new Outcome("sent", null, externalId, via);
        }

        static Outcome failed(String error) {
            return new Outcome("failed", error, null, "none");
        }

        static Outcome mock() {
            return new Outcome("mock", MOCK_REASON, "mock", "mock");
        }

        boolean delivered() {
            return "sent".equals(status);
        }
    }
}
