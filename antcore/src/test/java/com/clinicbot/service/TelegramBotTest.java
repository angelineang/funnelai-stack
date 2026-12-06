package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelegramBotTest {

    @Test
    void secretIsHexAndStable() {
        String secret = TelegramBot.secret("12345:abc");
        assertEquals(64, secret.length());
        assertTrue(secret.matches("[0-9a-f]{64}"));
        assertEquals(secret, TelegramBot.secret("12345:abc"));
    }

    @Test
    void readsATextMessage() {
        TelegramBot.Incoming incoming = TelegramBot.read(
                "{\"message\":{\"chat\":{\"id\":42},\"text\":\"book tomorrow\"}}");
        assertEquals("42", incoming.getChatId());
        assertEquals("book tomorrow", incoming.getText());
    }

    @Test
    void ignoresEditsAndEmptyBodies() {
        assertNull(TelegramBot.read(""));
        assertNull(TelegramBot.read("{\"edited_message\":{\"chat\":{\"id\":1},\"text\":\"hi\"}}"));
    }
}
