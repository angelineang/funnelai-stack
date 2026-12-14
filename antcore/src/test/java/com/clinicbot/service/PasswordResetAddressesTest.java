package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordResetAddressesTest {

    @Test
    void mailboxSkipsUsernamesAndDemoLocals() {
        assertNull(PasswordResetAddresses.mailbox("angeline"));
        assertNull(PasswordResetAddresses.mailbox("billing@demo-clinic.local"));
        assertEquals("owner@clinic.com", PasswordResetAddresses.mailbox(" owner@clinic.com "));
    }

    @Test
    void usernameEmailIsUsedWhenTheLoginIsNotAnEmail() {
        assertEquals("owner@clinic.com",
                PasswordResetAddresses.deliverable("angeline", "owner@clinic.com", null));
        assertEquals("owner@clinic.com",
                PasswordResetAddresses.deliverable("billing@demo-clinic.local", null, "owner@clinic.com"));
    }

    @Test
    void hashIsStableAndTheLinkExpires() {
        assertEquals(PasswordResetAddresses.hash("abc"), PasswordResetAddresses.hash("abc"));
        assertEquals(64, PasswordResetAddresses.hash("abc").length());
        Instant now = Instant.parse("2026-12-14T02:00:00Z");
        assertTrue(PasswordResetAddresses.usable(now.plus(30, ChronoUnit.MINUTES), now));
        assertFalse(PasswordResetAddresses.usable(now, now));
        assertFalse(PasswordResetAddresses.usable(null, now));
    }
}
