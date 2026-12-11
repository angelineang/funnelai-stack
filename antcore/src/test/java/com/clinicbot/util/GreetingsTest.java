package com.clinicbot.util;

import org.junit.jupiter.api.Test;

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
}
