package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InboundMessageIdsTest {

    @Test
    void whatsAppMessageIdIsKeptForDedup() {
        String payload = "{\"entry\":[{\"changes\":[{\"value\":{\"messages\":[{\"id\":\"wamid.Haaa\",\"from\":\"601137249123\"}]}}]}]}";
        List<String> ids = InboundMessageIds.fromPayload(payload);
        assertEquals(1, ids.size());
        assertEquals("wamid.Haaa", ids.get(0));
    }

    @Test
    void statusCallbackHasNoMessageId() {
        String payload = "{\"entry\":[{\"changes\":[{\"value\":{\"statuses\":[{\"id\":\"wamid.1\",\"status\":\"delivered\"}]}}]}]}";
        assertTrue(InboundMessageIds.fromPayload(payload).isEmpty());
    }

    @Test
    void messengerMidIsKept() {
        String payload = "{\"object\":\"page\",\"entry\":[{\"messaging\":[{\"message\":{\"mid\":\"m_1\",\"text\":\"hi\"}}]}]}";
        List<String> ids = InboundMessageIds.fromPayload(payload);
        assertEquals(1, ids.size());
        assertEquals("m_1", ids.get(0));
    }
}
