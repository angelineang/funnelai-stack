package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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
        assertEquals("neutral", emotionService.classifyKeywords(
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

    @Test
    void eagerBookingIntentIsExcited() {
        assertEquals("excited", emotionService.classifyKeywords("I want to book, when can I come?"));
        assertEquals("excited", emotionService.classifyKeywords("nak book appointment, tak sabar"));
        assertEquals("excited", emotionService.classifyKeywords("想预约，尽快"));
    }

    @Test
    void coldInterestIsDisinterested() {
        assertEquals("disinterested", emotionService.classifyKeywords("not interested, maybe later"));
        assertEquals("disinterested", emotionService.classifyKeywords("tak minat, tengok dulu"));
        assertEquals("disinterested", emotionService.classifyKeywords("没兴趣，看看而已"));
    }

    @Test
    void withoutLlmNeutralStaysNeutral() {
        assertEquals("neutral", emotionService.classify("hi what treatments do you have"));
    }

    @Test
    void parseLabelAcceptsKnownLabelsOnly() {
        assertEquals("excited", EmotionService.parseLabel("excited"));
        assertEquals("price_sensitive", EmotionService.parseLabel("price_sensitive!"));
        assertEquals("disinterested", EmotionService.parseLabel("  Disinterested\n"));
        assertNull(EmotionService.parseLabel("happy"));
        assertNull(EmotionService.parseLabel(""));
    }
}
