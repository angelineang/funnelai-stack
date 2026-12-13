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
    void priceSensitiveStaysWarm() {
        assertTrue(RagService.toneInstruction("price_sensitive").toLowerCase().contains("warm"));
    }

    @Test
    void neutralAndDisinterestedSoftPush() {
        String neutral = RagService.toneInstruction("neutral").toLowerCase();
        assertTrue(neutral.contains("warm"));
        assertTrue(neutral.contains("soft push"));
        String cold = RagService.toneInstruction("disinterested").toLowerCase();
        assertTrue(cold.contains("soft push"));
        assertTrue(cold.contains("warm"));
        assertTrue(RagService.toneInstruction(null).toLowerCase().contains("soft push"));
    }

    @Test
    void excitedMatchesEnergy() {
        String tone = RagService.toneInstruction("excited").toLowerCase();
        assertTrue(tone.contains("excit"));
        assertTrue(tone.contains("next step") || tone.contains("book"));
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
