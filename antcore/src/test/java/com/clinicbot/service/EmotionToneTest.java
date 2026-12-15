package com.clinicbot.service;

import com.clinicbot.service.impl.CompanyVoiceServiceImpl;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class EmotionToneTest {

    private final CompanyVoiceService voice = new CompanyVoiceServiceImpl();

    @Test
    void anxiousCalmsCustomer() {
        String tone = voice.tone("anxious");
        assertTrue(tone.toLowerCase().contains("calm"));
        assertTrue(tone.toLowerCase().contains("reassur") || tone.toLowerCase().contains("worry"));
    }

    @Test
    void priceSensitiveStaysWarm() {
        assertTrue(voice.tone("price_sensitive").toLowerCase().contains("warm"));
    }

    @Test
    void neutralAndDisinterestedSoftPush() {
        String neutral = voice.tone("neutral").toLowerCase();
        assertTrue(neutral.contains("warm"));
        assertTrue(neutral.contains("soft push"));
        String cold = voice.tone("disinterested").toLowerCase();
        assertTrue(cold.contains("soft push"));
        assertTrue(cold.contains("warm"));
        assertTrue(voice.tone(null).toLowerCase().contains("soft push"));
    }

    @Test
    void excitedMatchesEnergy() {
        String tone = voice.tone("excited").toLowerCase();
        assertTrue(tone.contains("excit"));
        assertTrue(tone.contains("next step") || tone.contains("book"));
    }

    @Test
    void angryAndFrustratedKeepSpecialTones() {
        assertTrue(voice.tone("angry").toLowerCase().contains("apologize"));
        assertTrue(voice.tone("frustrated").toLowerCase().contains("patient"));
    }

    @Test
    void sadToneIsSweetAndComforting() {
        String tone = voice.tone("sad").toLowerCase();
        assertTrue(tone.contains("warm"));
        assertTrue(tone.contains("sweet"));
        assertTrue(tone.contains("comfort"));
        assertTrue(tone.contains("confidence") || tone.contains("kindness"));
    }
}
