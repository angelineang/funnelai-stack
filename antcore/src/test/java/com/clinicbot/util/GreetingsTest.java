package com.clinicbot.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GreetingsTest {

    @Test
    void plainHellosAreGreetings() {
        assertTrue(Greetings.isOnly("Halo"));
        assertTrue(Greetings.isOnly("halo!"));
        assertTrue(Greetings.isOnly("Hi"));
        assertTrue(Greetings.isOnly("hello"));
        assertTrue(Greetings.isOnly("hai"));
        assertTrue(Greetings.isOnly("Good morning"));
        assertTrue(Greetings.isOnly("你好"));
        assertTrue(Greetings.isOnly("哈咯"));
        assertTrue(Greetings.isOnly("哈罗"));
        assertTrue(Greetings.isOnly("哈喽"));
    }

    @Test
    void treatmentOrLongMessagesAreNotGreetings() {
        assertFalse(Greetings.isOnly("Halo laser"));
        assertFalse(Greetings.isOnly("Halo treatment price"));
        assertFalse(Greetings.isOnly("What is Halo?"));
        assertFalse(Greetings.isOnly("hi, how much is botox?"));
        assertFalse(Greetings.isOnly(""));
        assertFalse(Greetings.isOnly(null));
    }

    @Test
    void kindMatchesTimeOfDayAndWarmKeysRotate() {
        assertEquals(Greetings.Kind.MORNING, Greetings.kind("good morning"));
        assertEquals(Greetings.Kind.MORNING, Greetings.kind("早上好"));
        assertEquals(Greetings.Kind.AFTERNOON, Greetings.kind("selamat petang"));
        assertEquals(Greetings.Kind.EVENING, Greetings.kind("晚上好"));
        assertEquals(Greetings.Kind.GENERAL, Greetings.kind("哈咯"));

        assertEquals("bot.greeting.morning", Greetings.replyKey("Good morning!", 0));
        assertEquals("bot.greeting.afternoon", Greetings.replyKey("good afternoon", 99));
        assertEquals("bot.greeting.evening", Greetings.replyKey("good night", 1));
        assertEquals("bot.greeting.warm1", Greetings.replyKey("hi", 0));
        assertEquals("bot.greeting.warm2", Greetings.replyKey("哈咯", 1));
        assertEquals("bot.greeting.warm3", Greetings.replyKey("hello", 2));
        assertEquals("bot.greeting.warm4", Greetings.replyKey("hey", 3));
        assertEquals("bot.greeting.warm1", Greetings.replyKey("hai", 4));
    }
}
