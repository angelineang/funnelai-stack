package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    @Test
    void diagnosticNamesFieldViolations() {
        String body = "{\"error\":{\"code\":400,\"status\":\"INVALID_ARGUMENT\","
                + "\"message\":\"Invalid loyalty class\","
                + "\"details\":[{\"violations\":[{\"field\":\"programLogo\","
                + "\"description\":\"is required\"}]}]}}";
        String d = WalletGoogleClient.diagnostic("POST loyaltyClass (create class)", 400, body);
        assertTrue(d.contains("POST loyaltyClass (create class)"));
        assertTrue(d.contains("Field violations: programLogo: is required"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void loyaltyClassCarriesRequiredProgramLogo() {
        WalletPassPayloads.Card card = new WalletPassPayloads.Card();
        card.tenantName = "Nuvo Clinic";
        card.event = "Aqua Shine Facial Buy 2 Free 1";
        Map<String, Object> loyaltyClass = WalletPassPayloads.googleClass(
                card, "123.antcore_stamp_1_promo", "https://antcore.ai/api/auth/logo/nuvo");
        Map<String, Object> logo = (Map<String, Object>) loyaltyClass.get("programLogo");
        Map<String, Object> sourceUri = (Map<String, Object>) logo.get("sourceUri");
        assertEquals("https://antcore.ai/api/auth/logo/nuvo", sourceUri.get("uri"));
        assertEquals("UNDER_REVIEW", loyaltyClass.get("reviewStatus"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void loyaltyClassLogoFallsBackToPublicHttps() {
        WalletPassPayloads.Card card = new WalletPassPayloads.Card();
        card.tenantName = "Nuvo Clinic";
        card.event = "Stamp card";
        Map<String, Object> loyaltyClass = WalletPassPayloads.googleClass(
                card, "123.antcore_stamp_1_promo", "http://localhost:8080/logo.png");
        Map<String, Object> logo = (Map<String, Object>) loyaltyClass.get("programLogo");
        Map<String, Object> sourceUri = (Map<String, Object>) logo.get("sourceUri");
        assertEquals(WalletPassPayloads.DEFAULT_PROGRAM_LOGO_URL, sourceUri.get("uri"));
    }

    @Test
    void loyaltyObjectHasNoClassOnlyFields() {
        WalletPassPayloads.Card card = new WalletPassPayloads.Card();
        card.customerName = "Member";
        Map<String, Object> object = WalletPassPayloads.googleObject(
                card, "123.class", "123.object", "token");
        assertFalse(object.containsKey("hexBackgroundColor"));
        assertEquals("ACTIVE", object.get("state"));
    }
}
