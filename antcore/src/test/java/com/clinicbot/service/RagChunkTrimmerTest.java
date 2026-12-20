package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RagChunkTrimmerTest {

    @Test
    void trimKeepsTheItemNameAndItsPrice() {
        String chunk = ""
                + "Welcome to the clinic. We opened in 2019 and have three treatment rooms.\n"
                + "The waiting area has magazines and a water dispenser.\n"
                + "Staff lockers are on the second floor.\n"
                + "The cafe next door sells coffee until 6pm.\n"
                + "Hydrafacial RM388 for one session.\n"
                + "Please book on WhatsApp before you come.\n"
                + "Thank you for reading this long price list and our house rules.\n"
                + "Wifi is free in the lobby for every visitor.";

        String trimmed = RagChunkTrimmer.trim("How much is Hydrafacial?", chunk);

        assertTrue(trimmed.contains("Hydrafacial"));
        assertTrue(trimmed.contains("RM388"));
        assertFalse(trimmed.contains("The waiting area has magazines"));
        assertTrue(trimmed.length() < chunk.length());
    }

    @Test
    void originalChunkStaysWhenATrimWouldDropThePrice() {
        String chunk = ""
                + "Botox is a wrinkle treatment used at this clinic for many years.\n"
                + "Staff will explain the steps during the visit.\n"
                + "The room is cleaned between each customer.\n"
                + "Please arrive early and wait to be called.\n"
                + "The current fee is RM450 after the doctor confirms the units.\n"
                + "Bring your IC and wear a mask in the lobby.";

        String trimmed = RagChunkTrimmer.trim("How much is Botox?", chunk);

        assertEquals(chunk, trimmed);
        assertTrue(trimmed.contains("RM450"));
        assertTrue(trimmed.contains("Botox"));
    }
}
