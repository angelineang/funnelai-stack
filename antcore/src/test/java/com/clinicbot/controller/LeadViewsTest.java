package com.clinicbot.controller;

import com.clinicbot.domain.BookingRequest;
import com.clinicbot.domain.ChatLog;
import com.clinicbot.domain.Lead;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LeadViewsTest {

    @Test
    void bookingDetailMapsLeadAndLeavesMissingBlank() {
        BookingRequest booking = new BookingRequest();
        booking.setWaUser("601111");
        booking.setName("Aina");
        booking.setPhone("012-000");
        booking.setPreferredDate("Saturday");
        booking.setIc("901231-14-5678");

        Lead lead = new Lead();
        lead.setWaUser("601111");
        lead.setName("Aina");
        lead.setPhone("012-000");
        lead.setIc("901231-14-5678");
        lead.setMainConcern("acne");
        lead.setOccupation("teacher");
        lead.setReferralSource("Instagram");
        lead.setVisitType("first");

        Map<String, Object> row = LeadViews.bookingDetail(booking, lead);
        assertEquals("Aina", row.get("name"));
        assertEquals("012-000", row.get("contact"));
        assertEquals("901231-**-****", row.get("ic"));
        assertEquals("Saturday", row.get("preferredDate"));
        assertEquals("acne", row.get("mainConcern"));
        assertEquals("teacher", row.get("occupation"));
        assertNull(row.get("budget"));
        assertEquals("Instagram", row.get("referralSource"));
        assertEquals("first", row.get("visitType"));
        assertNull(row.get("previousTreatments"));
    }

    @Test
    void rejectedBookingIsNotMarkedBooked() {
        BookingRequest booking = new BookingRequest();
        booking.setWaUser("601111");
        booking.setStatus(BookingRequest.REJECTED);
        Map<String, Object> row = LeadViews.bookingDetail(booking, null);
        assertEquals("REJECTED", row.get("status"));
        assertEquals(Boolean.FALSE, row.get("booked"));
    }

    @Test
    void bookingDetailUsesLeadWhenBookingOmitsIcAndName() {
        BookingRequest booking = new BookingRequest();
        booking.setWaUser("601999");
        booking.setPreferredDate("");
        Lead lead = new Lead();
        lead.setName("Mei");
        lead.setIc("880101-10-1234");
        lead.setPreferredDay("Monday");
        lead.setPreviousTreatments("none stated");

        Map<String, Object> row = LeadViews.bookingDetail(booking, lead);
        assertEquals("Mei", row.get("name"));
        assertEquals("601999", row.get("contact"));
        assertEquals("880101-**-****", row.get("ic"));
        assertEquals("Monday", row.get("preferredDate"));
        assertEquals("none stated", row.get("previousTreatments"));
        assertNull(row.get("occupation"));
        assertNull(row.get("mainConcern"));
        assertNull(row.get("budget"));
        assertNull(row.get("referralSource"));
        assertNull(row.get("visitType"));
    }

    @Test
    void activityUsesLeadNameAndPhoneOrFallsBackToWaUser() {
        ChatLog chat = new ChatLog();
        chat.setWaUser("601234");
        chat.setQuestion("Can I book Saturday?");
        chat.setAnswer("What is your name?");
        chat.setCreatedAt(Instant.parse("2026-12-02T01:00:00Z"));

        Lead lead = new Lead();
        lead.setName("Aina");
        lead.setPhone("012345");
        Map<String, Object> named = LeadViews.chatActivity(chat, lead);
        assertEquals("Aina", named.get("name"));
        assertEquals("012345", named.get("contact"));
        assertEquals("What is your name?", named.get("answer"));
        assertEquals("Can I book Saturday?", named.get("question"));
        assertEquals("2026-12-02T01:00:00Z", named.get("time"));
        assertEquals("2026-12-02T01:00:00Z", named.get("createdAt"));
        assertEquals("2026-12-02T01:00:00Z", named.get("at"));

        Map<String, Object> unnamed = LeadViews.chatActivity(chat, null);
        assertEquals("601234", unnamed.get("name"));
        assertEquals("601234", unnamed.get("contact"));
        assertEquals("What is your name?", unnamed.get("answer"));
        assertEquals("whatsapp", unnamed.get("channel"));
    }

    @Test
    void activityLabelsAFacebookThread() {
        ChatLog chat = new ChatLog();
        chat.setWaUser("1234567890");
        chat.setQuestion("Hello");
        chat.setAnswer("Hi");
        Lead lead = new Lead();
        lead.setChannel("facebook");
        lead.setName("Aina");
        Map<String, Object> row = LeadViews.chatActivity(chat, lead);
        assertEquals("facebook", row.get("channel"));
        assertEquals("Aina", row.get("name"));
    }

    @Test
    void messengerPsidIsChannelIdNotContact() {
        ChatLog chat = new ChatLog();
        chat.setWaUser("1234567890123456");
        chat.setQuestion("Hi");
        chat.setAnswer("Hello");
        Lead lead = new Lead();
        lead.setChannel("facebook");
        lead.setName("Aina");
        Map<String, Object> row = LeadViews.chatActivity(chat, lead);
        assertNull(row.get("contact"));
        assertEquals("Messenger ID", row.get("channelIdLabel"));
        assertEquals("\u2022\u2022\u2022\u20223456", row.get("channelIdMasked"));

        lead.setPhone("0123456789");
        Map<String, Object> withPhone = LeadViews.chatActivity(chat, lead);
        assertEquals("0123456789", withPhone.get("contact"));
    }

    @Test
    void leadAndAnswersMaskIcEverywhere() {
        Lead lead = new Lead();
        lead.setWaUser("601111");
        lead.setIc("901231145678");
        lead.setCustomAnswers("{\"ic\":\"901231-14-5678\",\"note\":\"ok\"}");
        Map<String, Object> row = LeadViews.lead(lead);
        assertEquals("901231-**-****", row.get("ic"));
        @SuppressWarnings("unchecked")
        Map<String, Object> profile = (Map<String, Object>) row.get("profile");
        assertEquals("901231-**-****", profile.get("ic"));
        assertTrue(String.valueOf(row.get("customAnswers")).contains("901231-**-****"));
        assertTrue(!String.valueOf(row.get("customAnswers")).contains("5678"));

        BookingRequest booking = new BookingRequest();
        booking.setWaUser("601111");
        booking.setAnswers("[{\"field\":\"ic\",\"question\":\"IC number\",\"answer\":\"901231-14-5678\"},"
                + "{\"field\":\"note\",\"question\":\"Note\",\"answer\":\"ok\"}]");
        Map<String, Object> bookingRow = LeadViews.booking(booking);
        assertTrue(String.valueOf(bookingRow.get("answers")).contains("901231-**-****"));
        assertTrue(!String.valueOf(bookingRow.get("answers")).contains("5678"));
    }
}
