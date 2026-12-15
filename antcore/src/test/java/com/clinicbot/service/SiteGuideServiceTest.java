package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SiteGuideServiceTest {

    private final SiteGuideService guide = new SiteGuideService();

    @Test
    void facebookPostIsNotABooking() {
        String answer = guide.answer("how do I post on facebook");
        assertTrue(answer.contains("Facebook"));
        assertFalse(answer.contains("Monday to Saturday"));
    }

    @Test
    void twoQuestionsAreBothAnswered() {
        String answer = guide.answer("how do I book a slot and where is the stamp card?");
        assertTrue(answer.contains("Monday to Saturday"));
        assertTrue(answer.contains("stamp"));
    }

    @Test
    void forgotPasswordSendsALink() {
        String answer = guide.answer("I forgot my password");
        assertTrue(answer.contains("Forgot password"));
        assertTrue(answer.contains("30 minutes"));
    }

    @Test
    void googleSignInStaysInviteOnly() {
        String answer = guide.answer("How do I use Google sign in?");
        assertTrue(answer.contains("Continue with Google"));
        assertTrue(answer.contains("already a user"));
    }

    @Test
    void reminderGoesOutBeforeTheSlot() {
        String answer = guide.answer("Do you send appointment reminders?");
        assertTrue(answer.contains("24 hours"));
        assertTrue(answer.contains("WhatsApp"));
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
    void trainTheBotGivesEnglishClicks() {
        String answer = guide.answer("how to train the bot here");
        assertTrue(answer.contains("Train the bot"));
        assertTrue(answer.contains("Save text"));
        assertTrue(answer.contains("Upload file"));
        assertFalse(answer.contains("Latih"));
        assertFalse(answer.contains("peribadi"));
    }

    @Test
    void malayTrainingQuestionStaysMalay() {
        String answer = guide.answer("macam mana nak latih bot");
        assertTrue(answer.contains("Simpan teks"));
        assertTrue(answer.contains("Muat naik fail"));
    }

    @Test
    void oneCommandNamesFacebookAndTen() {
        String answer = guide.answer("15s video and post Monday to Wednesday");
        assertTrue(answer.contains("Facebook"));
        assertTrue(answer.contains("10:00"));
        assertTrue(answer.contains("not attached"));
    }

    @Test
    void todayStripNamesKualaLumpur() {
        String answer = guide.answer("what is on the dashboard today");
        assertTrue(answer.contains("Asia/Kuala Lumpur"));
        assertTrue(answer.contains("Revenue stays 0"));
    }

    @Test
    void chineseQuestionStaysChinese() {
        String answer = guide.answer("怎么登录？");
        assertTrue(answer.contains("仪表板") || answer.contains("登录"));
    }
}
