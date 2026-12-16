package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalIdleSignOutTest {

    @Test
    void superuserStaysSignedInPastTheIdleLimit() {
        Instant seen = Instant.parse("2026-12-17T00:00:00Z");
        Instant later = seen.plusSeconds(24 * 60 * 60);
        assertFalse(PortalAuthService.idleSignOut(true, seen, later, 10));
        assertTrue(PortalAuthService.idleSignOut(false, seen, later, 10));
    }
}
