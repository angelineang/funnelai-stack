package com.clinicbot.service;

import com.clinicbot.util.WhatsAppIdentity;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WhatsAppBsuidIdentityTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void usernameOnlyPayloadResolvesBsuidAndUsername() throws Exception {
        JsonNode value = mapper.readTree("{"
                + "\"contacts\":[{\"user_id\":\"MY.13491208655302741918\","
                + "\"profile\":{\"username\":\"darryldrazen\"}}],"
                + "\"messages\":[{\"from_user_id\":\"MY.13491208655302741918\","
                + "\"from_logical_id\":\"MY.13491208655302741918\",\"type\":\"text\","
                + "\"text\":{\"body\":\"Hi\"}}]}");
        WhatsAppInboundService.Identity identity = WhatsAppInboundService.identityFor(
                value.path("messages").get(0), value.path("contacts"));
        assertNull(identity.phone);
        assertEquals("MY.13491208655302741918", identity.bsuid);
        assertEquals("darryldrazen", identity.username);
        assertEquals("darryldrazen", identity.profileName);
    }

    @Test
    void phonePayloadKeepsPhoneAndBsuid() throws Exception {
        JsonNode value = mapper.readTree("{"
                + "\"contacts\":[{\"wa_id\":\"601137249123\",\"user_id\":\"MY.9999\","
                + "\"profile\":{\"name\":\"Angeline Ang\"}}],"
                + "\"messages\":[{\"from\":\"601137249123\",\"from_user_id\":\"MY.9999\","
                + "\"type\":\"text\",\"text\":{\"body\":\"Halo\"}}]}");
        WhatsAppInboundService.Identity identity = WhatsAppInboundService.identityFor(
                value.path("messages").get(0), value.path("contacts"));
        assertEquals("601137249123", identity.phone);
        assertEquals("MY.9999", identity.bsuid);
        assertEquals("Angeline Ang", identity.profileName);
    }

    @Test
    void bsuidReplyUsesRecipientNotTo() {
        ObjectNode body = mapper.createObjectNode();
        MetaWhatsAppService.putRecipient(body, "MY.13491208655302741918");
        assertEquals("MY.13491208655302741918", body.path("recipient").asText());
        assertFalse(body.has("to"));
        ObjectNode phoneBody = mapper.createObjectNode();
        MetaWhatsAppService.putRecipient(phoneBody, "601137249123");
        assertEquals("601137249123", phoneBody.path("to").asText());
        assertFalse(phoneBody.has("recipient"));
        assertTrue(WhatsAppIdentity.isBsuid("MY.ENT.11815799212886844830"));
        assertFalse(WhatsAppIdentity.isBsuid("601137249123"));
    }

    @Test
    void error131030ExplainsTestNumberAllowlist() {
        String msg = MetaWhatsAppService.friendlySendError(
                "(#131030) Recipient phone number not in allowed list", "MY.12345");
        assertTrue(msg.contains("test-number restriction"));
        assertTrue(msg.contains("username cannot be added"));
        assertTrue(msg.contains("production business number"));
        assertEquals("other", MetaWhatsAppService.friendlySendError("other", "MY.12345"));
    }

    @Test
    void error100AuthorizationIsPlainOwnerWording() {
        String msg = MetaWhatsAppService.friendlySendError("(#100) Authorization Error", "60123456789");
        assertTrue(msg.contains("Reconnect WhatsApp in Dashboard"), msg);
        assertTrue(msg.contains("customer did not receive"), msg);
        assertFalse(msg.contains("(#100)"), msg);
        String legacy = MetaWhatsAppService.ownerDeliveryError(
                "WhatsApp send failed: (#100) Authorization Error");
        assertEquals(msg, legacy);
    }
}
