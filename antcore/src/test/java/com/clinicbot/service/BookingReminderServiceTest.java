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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 2026-12-23 bug: team confirmed 3:10am, 3:15am reminder bubble showed in
 * Chatbot but WhatsApp never received it. The bubble must now tell the truth.
 */
class BookingReminderServiceTest {

    private BookingRequestRepository bookings;
    private TenantRepository tenants;
    private LeadRepository leads;
    private ChatLogRepository chatLogs;
    private ConversationService conversation;
    private BookingAvailabilityService availability;
    private LocaleService locale;
    private MetaWhatsAppService whatsapp;
    private WaTemplateRepository templates;
    private CampaignService campaigns;
    private BookingReminderService service;
    private Tenant tenant;
    private BookingRequest booking;
    private final Instant now = Instant.parse("2026-12-22T19:15:00Z"); // 3:15am MYT

    @BeforeEach
    void setUp() {
        bookings = mock(BookingRequestRepository.class);
        tenants = mock(TenantRepository.class);
        leads = mock(LeadRepository.class);
        chatLogs = mock(ChatLogRepository.class);
        conversation = mock(ConversationService.class);
        availability = mock(BookingAvailabilityService.class);
        locale = mock(LocaleService.class);
        whatsapp = mock(MetaWhatsAppService.class);
        templates = mock(WaTemplateRepository.class);
        campaigns = mock(CampaignService.class);
        service = new BookingReminderService(bookings, tenants, leads, chatLogs, conversation,
                availability, locale, whatsapp, mock(FacebookMessengerService.class),
                mock(TelegramInboundService.class), templates, new MetaProperties(), campaigns);
        when(campaigns.ensureReminderTemplate(any(), eq("appointment_reminder")))
                .thenReturn(new CampaignService.ReminderTemplateResult(null, WaTemplate.PENDING,
                        "reminder template \"appointment_reminder\" was submitted to Meta and is PENDING approval; it will send automatically once approved."));

        tenant = new Tenant();
        tenant.setId(1L);
        tenant.setCode("nuvo");
        tenant.setLocale("en");
        when(tenants.findById(1L)).thenReturn(Optional.of(tenant));
        when(conversation.clinicPhoneNumberId(tenant)).thenReturn("pnid");
        when(availability.formatSlot(any())).thenReturn("Thu 24 Dec, 10:00 AM");
        when(locale.msg(eq("booking.reminder"), eq("en")))
                .thenReturn("Reminder: your appointment is {slot}. See you then.");
        when(chatLogs.findFirstByTenantIdAndWaUserAndQuestionAndAnswerOrderByIdDesc(
                any(), any(), any(), any())).thenReturn(Optional.empty());
        when(chatLogs.save(any(ChatLog.class))).thenAnswer(inv -> inv.getArgument(0));
        when(templates.findByTenantIdOrderByNameAsc(1L)).thenReturn(new ArrayList<WaTemplate>());

        booking = new BookingRequest();
        booking.setId(9L);
        booking.setTenantId(1L);
        booking.setWaUser("012-345 6789"); // stored local form, must canonicalise
        booking.setStatus(BookingRequest.CONFIRMED);
        booking.setSlotStart(now.plus(Duration.ofHours(6)));

        Lead lead = new Lead();
        lead.setTenantId(1L);
        lead.setWaUser("012-345 6789");
        lead.setName("Aisha");
        lead.setChannel("whatsapp");
        when(leads.findByTenantIdAndWaUser(1L, "012-345 6789")).thenReturn(Optional.of(lead));
    }

    private void lastInbound(Instant at) {
        ChatLog row = new ChatLog();
        row.setQuestion("hi, I want to book");
        row.setCreatedAt(at);
        List<ChatLog> page = new ArrayList<ChatLog>();
        page.add(row);
        when(chatLogs.findByTenantIdAndWaUserOrderByIdDesc(eq(1L), eq("012-345 6789"), any()))
                .thenReturn(page);
    }

    private ChatLog savedBubble() {
        ArgumentCaptor<ChatLog> captor = ArgumentCaptor.forClass(ChatLog.class);
        verify(chatLogs).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void insideWindowSendsFreeTextToCanonicalNumberAndMarksBubbleSent() {
        lastInbound(now.minus(Duration.ofHours(2)));
        when(whatsapp.sendText(eq("pnid"), eq("60123456789"), any())).thenReturn("wamid.1");

        assertTrue(service.sendOne(booking, now));

        verify(whatsapp).sendText(eq("pnid"), eq("60123456789"),
                eq("Reminder: your appointment is Thu 24 Dec, 10:00 AM. See you then."));
        ChatLog bubble = savedBubble();
        assertEquals("sent", bubble.getDeliveryStatus());
        assertEquals("wamid.1", bubble.getOutboundExternalId());
        assertNull(bubble.getDeliveryError());
        assertEquals(now, booking.getRemindedAt());
    }

    @Test
    void outsideWindowWithoutApprovedTemplateBubbleSaysNotDelivered() {
        lastInbound(now.minus(Duration.ofHours(30)));

        assertFalse(service.sendOne(booking, now));

        verify(whatsapp, never()).sendText(any(), any(), any());
        verify(whatsapp, never()).sendTemplate(any(), any(), any(), any(), any());
        ChatLog bubble = savedBubble();
        assertEquals("failed", bubble.getDeliveryStatus());
        assertTrue(bubble.getDeliveryError().contains("24h WhatsApp window"), bubble.getDeliveryError());
        assertTrue(bubble.getDeliveryError().contains("appointment_reminder"), bubble.getDeliveryError());
        assertTrue(bubble.getDeliveryError().contains("PENDING"), bubble.getDeliveryError());
        verify(campaigns).ensureReminderTemplate(any(), eq("appointment_reminder"));
        assertNull(booking.getRemindedAt()); // retries once a template is approved
    }

    @Test
    void outsideWindowUsesApprovedUtilityTemplate() {
        lastInbound(now.minus(Duration.ofHours(30)));
        WaTemplate template = new WaTemplate();
        template.setTenantId(1L);
        template.setName("appointment_reminder");
        template.setLanguage("en");
        template.setCategory("UTILITY");
        template.setStatus(WaTemplate.APPROVED);
        template.setBodyText("Hi {{1}}, reminder: your appointment is {{2}}.");
        when(templates.findByTenantIdOrderByNameAsc(1L))
                .thenReturn(Collections.singletonList(template));
        when(whatsapp.sendTemplate(eq("pnid"), eq("60123456789"), eq("appointment_reminder"),
                eq("en"), any())).thenReturn("wamid.2");

        assertTrue(service.sendOne(booking, now));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> vars = ArgumentCaptor.forClass(List.class);
        verify(whatsapp).sendTemplate(eq("pnid"), eq("60123456789"),
                eq("appointment_reminder"), eq("en"), vars.capture());
        assertEquals("Aisha", vars.getValue().get(0));
        assertEquals("Thu 24 Dec, 10:00 AM", vars.getValue().get(1));
        assertEquals("sent", savedBubble().getDeliveryStatus());
        assertEquals(now, booking.getRemindedAt());
    }

    @Test
    void outsideWindowSendsWhenEnsureFindsApprovedAfterSync() {
        lastInbound(now.minus(Duration.ofHours(30)));
        WaTemplate template = new WaTemplate();
        template.setTenantId(1L);
        template.setName("appointment_reminder");
        template.setLanguage("en");
        template.setCategory("UTILITY");
        template.setStatus(WaTemplate.APPROVED);
        template.setBodyText("Reminder: your appointment is {{1}}. See you then.");
        when(campaigns.ensureReminderTemplate(any(), eq("appointment_reminder")))
                .thenReturn(new CampaignService.ReminderTemplateResult(template, WaTemplate.APPROVED, null));
        when(whatsapp.sendTemplate(eq("pnid"), eq("60123456789"), eq("appointment_reminder"),
                eq("en"), any())).thenReturn("wamid.3");

        assertTrue(service.sendOne(booking, now));
        assertEquals("sent", savedBubble().getDeliveryStatus());
        assertEquals(now, booking.getRemindedAt());
    }

    @Test
    void outsideWindowRejectedTemplateBubbleShowsReason() {
        lastInbound(now.minus(Duration.ofHours(30)));
        when(campaigns.ensureReminderTemplate(any(), eq("appointment_reminder")))
                .thenReturn(new CampaignService.ReminderTemplateResult(null, WaTemplate.REJECTED,
                        "reminder template \"appointment_reminder\" is REJECTED at Meta (INVALID_FORMAT); fix it in WhatsApp Campaigns / Meta Business Suite — it is not auto-resubmitted."));

        assertFalse(service.sendOne(booking, now));
        ChatLog bubble = savedBubble();
        assertTrue(bubble.getDeliveryError().contains("REJECTED"), bubble.getDeliveryError());
        assertTrue(bubble.getDeliveryError().contains("INVALID_FORMAT"), bubble.getDeliveryError());
        assertNull(booking.getRemindedAt());
    }

    @Test
    void mockMetaBubbleSaysMockAndBookingStaysUnmarked() {
        lastInbound(now.minus(Duration.ofHours(1)));
        when(whatsapp.sendText(any(), any(), any())).thenReturn("mock");

        assertFalse(service.sendOne(booking, now));

        ChatLog bubble = savedBubble();
        assertEquals("mock", bubble.getDeliveryStatus());
        assertTrue(bubble.getDeliveryError().contains("APP_MOCK_META"), bubble.getDeliveryError());
        assertNull(booking.getRemindedAt());
    }

    @Test
    void invalidPhoneBubbleExplainsAndNothingSent() {
        booking.setWaUser("walk-in");
        Lead lead = new Lead();
        lead.setTenantId(1L);
        lead.setWaUser("walk-in");
        lead.setChannel("whatsapp");
        when(leads.findByTenantIdAndWaUser(1L, "walk-in")).thenReturn(Optional.of(lead));

        assertFalse(service.sendOne(booking, now));

        verify(whatsapp, never()).sendText(any(), any(), any());
        ChatLog bubble = savedBubble();
        assertEquals("failed", bubble.getDeliveryStatus());
        assertTrue(bubble.getDeliveryError().contains("not a valid WhatsApp number"),
                bubble.getDeliveryError());
        assertNull(booking.getRemindedAt());
    }

    @Test
    void metaRejectionLandsOnBubbleWithReason() {
        lastInbound(now.minus(Duration.ofHours(1)));
        when(whatsapp.sendText(any(), any(), any()))
                .thenThrow(new IllegalStateException("WhatsApp send failed: (#131031) Business Account locked"));

        assertFalse(service.sendOne(booking, now));

        ChatLog bubble = savedBubble();
        assertEquals("failed", bubble.getDeliveryStatus());
        assertTrue(bubble.getDeliveryError().contains("131031"), bubble.getDeliveryError());
        assertNull(booking.getRemindedAt());
    }
}
