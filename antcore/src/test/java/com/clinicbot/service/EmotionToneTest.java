package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class EmotionToneTest {

    @Test
    void anxiousCalmsCustomer() {
        String tone = RagService.toneInstruction("anxious");
        assertTrue(tone.toLowerCase().contains("calm"));
        assertTrue(tone.toLowerCase().contains("reassur") || tone.toLowerCase().contains("worry"));
    }

    @Test
    void priceSensitiveAndGeneralAreWarm() {
        assertTrue(RagService.toneInstruction("price_sensitive").toLowerCase().contains("warm"));
        assertTrue(RagService.toneInstruction("neutral").toLowerCase().contains("warm"));
        assertTrue(RagService.toneInstruction(null).toLowerCase().contains("warm"));
    }

    @Test
    void angryAndFrustratedKeepSpecialTones() {
        assertTrue(RagService.toneInstruction("angry").toLowerCase().contains("apologize"));
        assertTrue(RagService.toneInstruction("frustrated").toLowerCase().contains("patient"));
    }

    @Test
    void sadToneIsSweetAndComforting() {
        String tone = RagService.toneInstruction("sad").toLowerCase();
        assertTrue(tone.contains("warm"));
        assertTrue(tone.contains("sweet"));
        assertTrue(tone.contains("comfort"));
        assertTrue(tone.contains("confidence") || tone.contains("kindness"));
    }
}
