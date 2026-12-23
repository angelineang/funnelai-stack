package com.clinicbot.service;

import com.clinicbot.controller.PwaController;
import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import com.clinicbot.domain.PushNotificationLog;
import com.clinicbot.domain.PushPreference;
import com.clinicbot.repository.PushNotificationLogRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class PushNotificationServiceTest {

    @Test
    void perUserSwitches() {
        PushPreference pref = new PushPreference();
        assertTrue(PushNotificationService.typeEnabled(pref, "handover"));
        pref.setHandoverEnabled(false);
        pref.setBookingEnabled(false);
        assertFalse(PushNotificationService.typeEnabled(pref, "handover"));
        assertTrue(PushNotificationService.typeEnabled(pref, "new_lead"));
        assertFalse(PushNotificationService.typeEnabled(pref, "booking"));
        assertTrue(PushNotificationService.typeEnabled(pref, "test"));
        assertTrue(PushNotificationService.typeEnabled(null, "handover"));
    }

    @Test
    void localizedPushText() {
        assertEquals("Human handover needed",
                PushNotificationService.pushText("handover", "en", "Aisha")[0]);
        assertTrue(PushNotificationService.pushText("handover", "en", "Aisha")[1].contains("Aisha"));
        assertEquals("Perlu perhatian manusia",
                PushNotificationService.pushText("handover", "ms", "Aisha")[0]);
        assertEquals("需要人工跟进",
                PushNotificationService.pushText("handover", "zh", "Aisha")[0]);
        assertEquals("New lead", PushNotificationService.pushText("new_lead", "en", "")[0]);
        assertEquals("Lead baharu", PushNotificationService.pushText("new_lead", "ms", "")[0]);
        assertEquals("新 Lead", PushNotificationService.pushText("new_lead", "zh", "")[0]);
        // Booking copy is team-confirm, never a promised slot.
        String booking = PushNotificationService.pushText("booking", "en", "Aisha")[1];
        assertTrue(booking.contains("team confirmation"), booking);
        assertFalse(booking.toLowerCase().contains("confirmed"), booking);
    }

    @Test
    void payloadJsonEscapes() {
        String payload = PushNotificationService.payloadJson(
                "Ti\"tle", "line\nbreak", "/app?page=mobile", "tag", 3);
        assertTrue(payload.contains("\\\""), payload);
        assertTrue(payload.contains("\"badge\":3"), payload);
        assertFalse(payload.contains("\n"), payload);
    }

    @Test
    void skipSampleAndImportedLeads() {
        Lead sample = new Lead();
        sample.setTenantId(1L);
        sample.setWaUser("60110001111");
        assertTrue(PushNotificationService.skipLead(sample));
        Lead imported = new Lead();
        imported.setTenantId(1L);
        imported.setWaUser("60123456789");
        imported.setReferralSource("onboarding-import");
        assertTrue(PushNotificationService.skipLead(imported));
        Lead real = new Lead();
        real.setTenantId(1L);
        real.setWaUser("60123456789");
        assertFalse(PushNotificationService.skipLead(real));
    }

    @Test
    void bookingDetailUsesKlTime() {
        BookingRequest booking = new BookingRequest();
        booking.setName("Aisha");
        booking.setTreatment("Facial");
        booking.setSlotStart(Instant.parse("2026-12-23T02:00:00Z")); // 10:00 MYT
        String detail = PushNotificationService.bookingDetail(booking);
        assertTrue(detail.contains("Aisha"), detail);
        assertTrue(detail.contains("Facial"), detail);
        assertTrue(detail.contains("10:00"), detail);
    }

    @Test
    void claimDedupes() {
        PushNotificationLogRepository logRepo = Mockito.mock(PushNotificationLogRepository.class);
        PushNotificationService service = new PushNotificationService(
                Mockito.mock(WebPushService.class), null, null, logRepo, null, null, null);
        PushNotificationService.Event event = new PushNotificationService.Event(
                1L, "handover", "handover:9:123", "Aisha", "/app?page=mobile");
        when(logRepo.existsByDedupeKey("handover:9:123")).thenReturn(false, true);
        when(logRepo.save(any(PushNotificationLog.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        assertTrue(service.claim(event));
        assertFalse(service.claim(event));
    }

    @Test
    void iconIsRealPng() throws Exception {
        Method iconPng = PwaController.class.getDeclaredMethod("iconPng", int.class);
        iconPng.setAccessible(true);
        byte[] png = (byte[]) iconPng.invoke(null, 192);
        assertTrue(png.length > 500);
        assertEquals((byte) 0x89, png[0]);
        assertEquals((byte) 'P', png[1]);
        assertEquals((byte) 'N', png[2]);
        assertEquals((byte) 'G', png[3]);
    }

    private static Lead handoverLead(String reason, String handoverAt) {
        Lead lead = new Lead();
        lead.setTenantId(1L);
        lead.setWaUser("60123456789");
        lead.setHandover(Boolean.TRUE);
        lead.setHandoverReason(reason);
        lead.setHandoverAt(Instant.parse(handoverAt));
        return lead;
    }

    private static ChatLog turn(String question, String answer, String outcome, String at) {
        ChatLog log = new ChatLog();
        log.setQuestion(question);
        log.setAnswer(answer);
        log.setOutcome(outcome);
        log.setCreatedAt(Instant.parse(at));
        return log;
    }

    @Test
    void mobileInboxOnlyUnresolvedHandover() {
        Lead lead = handoverLead("complaint", "2026-12-23T10:00:00Z");
        // Bot only sent the handover notice -> still waiting on a human.
        assertTrue(PushNotificationService.needsHuman(lead, Collections.singletonList(
                turn("I want a refund", "Our team will confirm shortly.", "handover",
                        "2026-12-23T09:59:00Z"))));
        // Customer wrote again while handed over -> held turn.
        assertTrue(PushNotificationService.needsHuman(lead, Arrays.asList(
                turn("Hello?", "[held]", "handover", "2026-12-23T10:05:00Z"),
                turn("I want a refund", "Our team will confirm shortly.", "handover",
                        "2026-12-23T09:59:00Z"))));
        // Staff already replied -> resolved, even with the flag still on.
        assertFalse(PushNotificationService.needsHuman(lead, Arrays.asList(
                turn("[staff]", "[staff] We will refund you today.", null,
                        "2026-12-23T10:10:00Z"),
                turn("I want a refund", "Our team will confirm shortly.", "handover",
                        "2026-12-23T09:59:00Z"))));
        // Customer replied after staff -> waiting again.
        assertTrue(PushNotificationService.needsHuman(lead, Arrays.asList(
                turn("When exactly?", "[held]", "handover", "2026-12-23T10:20:00Z"),
                turn("[staff]", "[staff] We will refund you today.", null,
                        "2026-12-23T10:10:00Z"))));
        // Bot answered normally after handover started -> stale flag, exclude.
        assertFalse(PushNotificationService.needsHuman(lead, Collections.singletonList(
                turn("How much is Rejuran?", "We have four types of Rejuran.", "answered",
                        "2026-12-23T10:05:00Z"))));
        // Bot answered, then staff manually took over -> still needs human.
        assertTrue(PushNotificationService.needsHuman(lead, Collections.singletonList(
                turn("How much is Rejuran?", "We have four types of Rejuran.", "answered",
                        "2026-12-23T09:50:00Z"))));
        // Booking handover is the Bookings tab's job, not this inbox.
        Lead booking = handoverLead("booking", "2026-12-23T10:00:00Z");
        assertFalse(PushNotificationService.needsHuman(booking, Collections.singletonList(
                turn("Book facial tomorrow 2pm", "Booking request received.", "deterministic",
                        "2026-12-23T09:59:00Z"))));
        // ...unless the customer wrote again and is held waiting.
        assertTrue(PushNotificationService.needsHuman(booking, Arrays.asList(
                turn("Can change to 3pm?", "[held]", "handover", "2026-12-23T10:05:00Z"),
                turn("Book facial tomorrow 2pm", "Booking request received.", "deterministic",
                        "2026-12-23T09:59:00Z"))));
        // Promo/reminder outbound copies never decide; website handover, no turns.
        assertTrue(PushNotificationService.needsHuman(lead, Collections.singletonList(
                turn("[promo]", "Christmas Glow Deal RM188", null, "2026-12-23T10:30:00Z"))));
        assertTrue(PushNotificationService.needsHuman(
                handoverLead("website_handover", "2026-12-23T10:00:00Z"),
                Collections.<ChatLog>emptyList()));
        // Not handed over at all -> never in the handover inbox.
        Lead normal = handoverLead("complaint", "2026-12-23T10:00:00Z");
        normal.setHandover(Boolean.FALSE);
        assertFalse(PushNotificationService.needsHuman(normal, Collections.singletonList(
                turn("Halo", "Hi! How can I help?", "greeting", "2026-12-23T10:05:00Z"))));
    }

    @Test
    void snippetIsCustomerLineNotBotReply() {
        assertEquals("I want a refund", PushNotificationService.customerSnippet(Arrays.asList(
                turn("[promo]", "Christmas Glow Deal RM188", null, "2026-12-23T10:30:00Z"),
                turn("I want a refund", "Our team will confirm shortly.", "handover",
                        "2026-12-23T09:59:00Z"))));
        assertEquals("", PushNotificationService.customerSnippet(
                Collections.<ChatLog>emptyList()));
    }
}
