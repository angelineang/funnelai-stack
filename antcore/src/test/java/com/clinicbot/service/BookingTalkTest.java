package com.clinicbot.service;

import com.clinicbot.domain.Lead;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BookingTalkTest {

    @Test
    void aNamedDayAsksOnlyForTimeAndFirstVisit() {
        Lead lead = new Lead();
        lead.setPreferredDay("Wednesday (2026-12-27)");
        assertTrue(BookingTalk.aboutBooking("This coming Wednesday", lead));
        assertTrue(BookingTalk.missingTimeOrVisit(lead));
        assertEquals("What time would suit you best, and is this your first visit with us?",
                BookingTalk.nextQuestion(lead));
    }

    @Test
    void timeAndFirstVisitAreEnoughToListTheRequest() {
        Lead lead = new Lead();
        lead.setPreferredDay("Wednesday (2026-12-27)");
        lead.setPreferredTime("2pm");
        lead.setVisitType("first");
        assertTrue(BookingTalk.aboutBooking("Yes,first time, about 2pm", lead));
        assertFalse(BookingTalk.missingTimeOrVisit(lead));
        assertTrue(BookingTalk.readyToList(lead));
        assertTrue(BookingTalk.isYes("Yes"));
    }

    @Test
    void anUnrelatedMessageDoesNotStartTheShortBookingReply() {
        Lead lead = new Lead();
        assertFalse(BookingTalk.aboutBooking("My skin ichy", lead));
        assertFalse(BookingTalk.mentionsDay("My skin ichy"));
    }
}
