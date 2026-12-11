package com.clinicbot.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GreetingsTest {

    @Test
    void kindHintsTimeOfDayForFallbackCopy() {
        assertEquals(Greetings.Kind.MORNING, Greetings.kind("good morning"));
        assertEquals(Greetings.Kind.AFTERNOON, Greetings.kind("selamat petang"));
        assertEquals(Greetings.Kind.EVENING, Greetings.kind("good night"));
        assertEquals(Greetings.Kind.GENERAL, Greetings.kind("哈咯"));
        assertEquals("bot.greeting.morning", Greetings.replyKey("Good morning!", 0));
        assertEquals("bot.greeting.warm2", Greetings.replyKey("hi", 1));
    }
}
