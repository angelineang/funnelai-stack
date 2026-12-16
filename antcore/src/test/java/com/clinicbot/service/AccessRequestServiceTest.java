package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccessRequestServiceTest {

    @Test
    void mailboxRejectsBlankAndControlCharacters() {
        assertNull(AccessRequestService.mailbox(" "));
        assertNull(AccessRequestService.mailbox("not-an-email"));
        assertNull(AccessRequestService.mailbox("a@b.com\nBcc: evil@example.com"));
        assertEquals("owner@clinic.com", AccessRequestService.mailbox(" owner@clinic.com "));
    }

    @Test
    void planKeepsTheColonyNameOnly() {
        assertEquals("Grove", AccessRequestService.planLabel(" Grove "));
        assertEquals("", AccessRequestService.planLabel("Canopy<script>"));
        assertEquals("", AccessRequestService.planLabel(null));
    }

    @Test
    void letterGoesToTheAdminMailbox() {
        final List<String> sent = new ArrayList<String>();
        AccessRequestMail mail = new AccessRequestMail() {
            @Override
            public boolean configured() {
                return true;
            }

            @Override
            public void send(String replyTo, String subject, String text) {
                sent.add(replyTo + "|" + subject + "|" + text);
            }
        };
        new AccessRequestService(mail).request("owner@clinic.com", "Grove");
        assertEquals(1, sent.size());
        assertTrue(sent.get(0).startsWith("owner@clinic.com|Access request: owner@clinic.com|"));
        assertTrue(sent.get(0).contains("Plan: Grove"));
        assertTrue(sent.get(0).contains("Reply to this email"));
    }

    @Test
    void missingMailSetupIsAClearFailure() {
        AccessRequestMail mail = new AccessRequestMail() {
            @Override
            public boolean configured() {
                return false;
            }

            @Override
            public void send(String replyTo, String subject, String text) {
            }
        };
        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                new AccessRequestService(mail).request("owner@clinic.com", ""));
        assertEquals("Access requests are not set up on this server yet.", ex.getMessage());
    }

    @Test
    void bodyNamesMalaysiaTime() {
        ZonedDateTime when = ZonedDateTime.of(2026, 12, 17, 0, 30, 0, 0, ZoneId.of("Asia/Kuala_Lumpur"));
        String text = AccessRequestService.body("owner@clinic.com", "", when);
        assertTrue(text.contains("Email: owner@clinic.com"));
        assertTrue(text.contains("Plan: not chosen"));
        assertTrue(text.contains("17 Dec 2026, 12:30 AM (Malaysia time)"));
    }
}
