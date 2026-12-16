package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DirectBookingTest {

    @Test
    void aDirectRequestWaitsForTheTeam() {
        assertFalse(DirectBooking.reserveSlot(true, true, true));
        assertFalse(DirectBooking.confirmNow(true, true));
    }

    @Test
    void aFinishedQuestionnaireCanStillReserveAFreeSlot() {
        assertTrue(DirectBooking.reserveSlot(false, true, true));
        assertTrue(DirectBooking.confirmNow(false, true));
        assertFalse(DirectBooking.reserveSlot(false, true, false));
        assertFalse(DirectBooking.confirmNow(false, false));
        assertFalse(DirectBooking.reserveSlot(false, false, true));
    }

    @Test
    void oneMessageKeepsTheDayTimeAndPhone() {
        CustomerProfileExtractor extractor = new CustomerProfileExtractor(null);
        Map<String, String> fields = extractor.fallback(
                "I want to book a facial on Friday at 3pm. My name is Aina and my phone is 012-3456789.");
        assertEquals("Aina", fields.get("name"));
        assertEquals("0123456789", fields.get("phone"));
        assertEquals("Friday", fields.get("preferredDay"));
        assertEquals("3pm", fields.get("preferredTime"));
    }
}
