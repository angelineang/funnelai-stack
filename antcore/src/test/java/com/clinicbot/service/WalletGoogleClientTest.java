package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WalletGoogleClientTest {

    @Test
    void diagnosticKeepsGoogleReasonAndRedactsEmail() {
        String body = "{\"error\":{\"code\":403,\"status\":\"PERMISSION_DENIED\","
                + "\"message\":\"Service account wallet@proj.iam.gserviceaccount.com has no access\","
                + "\"errors\":[{\"reason\":\"forbidden\"}]}}";
        String d = WalletGoogleClient.diagnostic("POST loyaltyClass (create class)", 403, body);
        assertTrue(d.contains("HTTP 403"));
        assertTrue(d.contains("PERMISSION_DENIED"));
        assertTrue(d.contains("reason=forbidden"));
        assertTrue(d.contains("invite the service-account email as Admin"));
        assertFalse(d.contains("wallet@proj"));
    }

    @Test
    void diagnosticHandlesNonJsonBody() {
        String d = WalletGoogleClient.diagnostic("GET loyaltyClass", 500, "oops");
        assertTrue(d.contains("HTTP 500"));
    }
}
