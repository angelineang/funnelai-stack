package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoogleSignInServiceTest {

    @Test
    void portalStateIsOnlyTheSignInPrefix() {
        assertTrue(GoogleSignInService.isPortalState("sso.abc123456789"));
        assertFalse(GoogleSignInService.isPortalState("12"));
        assertFalse(GoogleSignInService.isPortalState("sso."));
        assertFalse(GoogleSignInService.isPortalState(null));
    }

    @Test
    void verifiedEmailIsRequired() {
        Map<String, Object> ok = new HashMap<String, Object>();
        ok.put("email", " Owner@Clinic.com ");
        ok.put("email_verified", Boolean.TRUE);
        assertEquals("Owner@Clinic.com", GoogleSignInService.verifiedEmail(ok));

        Map<String, Object> text = new HashMap<String, Object>();
        text.put("email", "a@b.co");
        text.put("email_verified", "true");
        assertEquals("a@b.co", GoogleSignInService.verifiedEmail(text));

        Map<String, Object> unverified = new HashMap<String, Object>();
        unverified.put("email", "a@b.co");
        unverified.put("email_verified", Boolean.FALSE);
        assertNull(GoogleSignInService.verifiedEmail(unverified));
        assertNull(GoogleSignInService.verifiedEmail(null));
    }
}
