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

    @Test
    void chinesePhrasesKeepTheSameOrder() {
        assertEquals("anxious", emotionService.classify("我有点害怕副作用"));
        assertEquals("price_sensitive", emotionService.classify("这个多少钱，太贵了"));
        assertEquals("angry", emotionService.classify("我要投诉"));
        assertEquals("frustrated", emotionService.classify("等太久了，太慢"));
    }

    @Test
    void detectsSadAboutRashes() {
        assertEquals("sad", emotionService.classify(
                "My skin so many rashes, I so sad like dying"));
    }

    @Test
    void detectsAnxiousWorry() {
        assertEquals("anxious", emotionService.classify("I'm scared about side effects"));
    }
}
