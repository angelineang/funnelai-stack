package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SiteGuideServiceTest {

    private final SiteGuideService guide = new SiteGuideService();

    @Test
    void googleSignInStaysInviteOnly() {
        String answer = guide.answer("How do I use Google sign in?");
        assertTrue(answer.contains("Continue with Google"));
        assertTrue(answer.contains("already a user"));
    }

    @Test
    void bookingNamesTheRealHours() {
        String answer = guide.answer("How does booking work?");
        assertTrue(answer.contains("Monday to Saturday"));
        assertTrue(answer.contains("Booked"));
    }

    @Test
    void phoneDoesNotPlaceACall() {
        String answer = guide.answer("Can the phone agent call the customer?");
        assertTrue(answer.contains("does not answer or place"));
    }

    @Test
    void unknownQuestionStaysOnTheSite() {
        String answer = guide.answer("What is the weather in Penang?");
        assertTrue(answer.contains("how to use this site"));
    }

    @Test
    void chineseQuestionStaysChinese() {
        String answer = guide.answer("怎么登录？");
        assertTrue(answer.contains("仪表板") || answer.contains("登录"));
    }
}
