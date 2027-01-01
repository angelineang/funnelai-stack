package com.clinicbot.service;

import com.clinicbot.domain.PortalUser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalLoginMatchTest {

    @Test
    void usernameMatchWinsOverADifferentEmailMatch() {
        PortalUser byUsername = account("darryllim", "darryl@antcore.ai");
        PortalUser byEmail = account("billing", "darryllim");
        assertSame(byUsername, PortalAuthService.preferLogin(byUsername, byEmail));
    }

    @Test
    void emailMatchIsUsedWhenNoUsernameMatches() {
        PortalUser byEmail = account(null, "billing@demo-clinic.local");
        assertSame(byEmail, PortalAuthService.preferLogin(null, byEmail));
    }

    @Test
    void lookupIsCaseInsensitiveAndNotPartial() {
        assertTrue(PortalAuthService.exactText("DarrylLim", "darryllim"));
        assertTrue(PortalAuthService.exactText("Billing@Demo-Clinic.Local", "billing@demo-clinic.local"));
        assertFalse(PortalAuthService.exactText("darryllim", "darryl"));
        assertFalse(PortalAuthService.exactText("billing@demo-clinic.local", "billing@"));
        assertFalse(PortalAuthService.exactText(null, "darryllim"));
    }

    @Test
    void displayEmailAndUsernameAreNotSwapped() {
        PortalUser adminCreated = account("owner@example.com", "ownerlogin");
        assertEquals("owner@example.com", PortalAuthService.displayEmail(adminCreated));
        assertEquals("ownerlogin", PortalAuthService.displayUsername(adminCreated));
        PortalUser emailOnly = account(null, "owner@example.com");
        assertEquals("owner@example.com", PortalAuthService.displayEmail(emailOnly));
        assertEquals("", PortalAuthService.displayUsername(emailOnly));
    }

    private static PortalUser account(String username, String email) {
        PortalUser user = new PortalUser();
        user.setUsername(username);
        user.setEmail(email);
        return user;
    }
}
