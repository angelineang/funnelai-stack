package com.clinicbot.service;

import com.clinicbot.service.FacebookMessengerPayload.Event;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FacebookMessengerPayloadTest {

    @Test
    void textMessageUsesThePageAndSender() {
        String raw = "{\"object\":\"page\",\"entry\":[{\"id\":\"111\",\"messaging\":[{"
                + "\"sender\":{\"id\":\"222\"},\"recipient\":{\"id\":\"111\"},"
                + "\"message\":{\"mid\":\"m1\",\"text\":\"Hello\"}}]}]}";
        assertTrue(FacebookMessengerPayload.isMessenger(raw));
        List<Event> events = FacebookMessengerPayload.parse(raw);
        assertEquals(1, events.size());
        assertEquals("111", events.get(0).getPageId());
        assertEquals("222", events.get(0).getSenderId());
        assertEquals("Hello", events.get(0).getText());
    }

    @Test
    void missedCallAndCallWindowAreSystemEventsNotCustomerText() {
        String raw = "{\"object\":\"page\",\"entry\":[{\"id\":\"111\",\"messaging\":["
                + "{\"sender\":{\"id\":\"222\"},\"recipient\":{\"id\":\"111\"},"
                + "\"message\":{\"mid\":\"sys1\",\"text\":\"You missed a call from Md Badul.\"}},"
                + "{\"sender\":{\"id\":\"222\"},\"recipient\":{\"id\":\"111\"},"
                + "\"message\":{\"mid\":\"sys2\",\"text\":\"You can call Md Badul Hassai within the next 7 days.\"}},"
                + "{\"sender\":{\"id\":\"222\"},\"recipient\":{\"id\":\"111\"},"
                + "\"message\":{\"mid\":\"m2\",\"text\":\"How much is skin booster?\"}}]}]}";
        List<Event> events = FacebookMessengerPayload.parse(raw);
        assertEquals(3, events.size());
        assertTrue(events.get(0).isSystem());
        assertTrue(events.get(1).isSystem());
        assertFalse(events.get(2).isSystem());
    }

    @Test
    void callPromptEchoIsSystemEventForTheCustomer() {
        String raw = "{\"object\":\"page\",\"entry\":[{\"id\":\"111\",\"messaging\":[{"
                + "\"sender\":{\"id\":\"111\"},\"recipient\":{\"id\":\"222\"},"
                + "\"message\":{\"mid\":\"cp1\",\"is_echo\":true,"
                + "\"attachments\":[{\"type\":\"template\",\"payload\":{\"template_type\":\"button\","
                + "\"text\":\"Call Nuvo Clinic\",\"buttons\":[{\"type\":\"phone_number\"}]}}]}}]}]}";
        List<Event> events = FacebookMessengerPayload.parse(raw);
        assertEquals(1, events.size());
        assertTrue(events.get(0).isSystem());
        assertEquals("111", events.get(0).getPageId());
        assertEquals("222", events.get(0).getSenderId());
        assertTrue(events.get(0).getText().contains("call prompt"));
    }

    @Test
    void echoesReadsAndWhatsAppAreNotCustomerText() {
        String echo = "{\"object\":\"page\",\"entry\":[{\"id\":\"111\",\"messaging\":[{"
                + "\"sender\":{\"id\":\"111\"},\"recipient\":{\"id\":\"222\"},"
                + "\"message\":{\"is_echo\":true,\"text\":\"bot\"}}]}]}";
        assertTrue(FacebookMessengerPayload.parse(echo).isEmpty());

        String read = "{\"object\":\"page\",\"entry\":[{\"id\":\"111\",\"messaging\":[{"
                + "\"sender\":{\"id\":\"222\"},\"recipient\":{\"id\":\"111\"},\"read\":{\"watermark\":1}}]}]}";
        assertTrue(FacebookMessengerPayload.parse(read).isEmpty());

        String whatsapp = "{\"object\":\"whatsapp_business_account\",\"entry\":[{\"changes\":[{\"value\":{"
                + "\"messages\":[{\"from\":\"6012\",\"type\":\"text\",\"text\":{\"body\":\"Hi\"}}]}}]}]}";
        assertFalse(FacebookMessengerPayload.isMessenger(whatsapp));
        assertTrue(FacebookMessengerPayload.parse(whatsapp).isEmpty());
    }
}
