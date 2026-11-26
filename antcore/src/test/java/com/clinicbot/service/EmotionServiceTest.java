package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EmotionServiceTest {

    private final EmotionService emotionService = new EmotionService();

    @Test
    void swearingComplaintStaysAngryEvenWithSensitiveSkin() {
        assertEquals("angry", emotionService.classify(
                "wat the fuck? after treatment my skin sensitive, i wan to complaint u?"));
    }

    @Test
    void slowWaitingWithoutSwearingIsFrustrated() {
        assertEquals("frustrated", emotionService.classify(
                "so slow, still waiting, kenapa lama"));
    }

    @Test
    void swearingWinsOverWaiting() {
        assertEquals("angry", emotionService.classify(
                "wat the fuck, still waiting too long"));
    }

    @Test
    void medicalWordsAloneAreNotAngry() {
        assertEquals("neutral", emotionService.classify(
                "after treatment my skin sensitive, redness"));
    }
}
