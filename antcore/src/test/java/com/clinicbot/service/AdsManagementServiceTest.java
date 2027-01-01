package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdsManagementServiceTest {

    @Test
    void budgetConvertsRmToCentsAndRejectsInvalid() {
        assertEquals(Long.valueOf(3000), AdsManagementService.budgetCents(30));
        assertEquals(Long.valueOf(1550), AdsManagementService.budgetCents("15.50"));
        assertNull(AdsManagementService.budgetCents(0));
        assertNull(AdsManagementService.budgetCents(-5));
        assertNull(AdsManagementService.budgetCents("abc"));
        assertNull(AdsManagementService.budgetCents(null));
    }

    @Test
    void objectiveWhitelistDefaultsToTraffic() {
        assertEquals("OUTCOME_LEADS", AdsManagementService.objective("outcome_leads"));
        assertEquals("OUTCOME_TRAFFIC", AdsManagementService.objective("HACK"));
        assertEquals("OUTCOME_TRAFFIC", AdsManagementService.objective(null));
    }

    @Test
    void activationRequiresExplicitConfirmation() {
        Map<String, Object> body = new HashMap<String, Object>();
        assertFalse(AdsManagementService.confirmed(body));
        body.put("confirmed", Boolean.TRUE);
        assertTrue(AdsManagementService.confirmed(body));
        body.put("confirmed", "true");
        assertFalse(AdsManagementService.confirmed(body));
    }

    @Test
    void scopeCheckIsExact() {
        assertTrue(AdsManagementService.scopeGranted("ads_read,ads_management", "ads_management"));
        assertFalse(AdsManagementService.scopeGranted("ads_read", "ads_management"));
        assertFalse(AdsManagementService.scopeGranted(null, "ads_management"));
    }

    @Test
    void scheduleParsesKlLocalTimeAndValidatesStatus() {
        // 2027-01-02T09:00 KL = 2027-01-02T01:00Z
        assertEquals(Long.valueOf(java.time.Instant.parse("2027-01-02T01:00:00Z").getEpochSecond()),
                AdsManagementService.scheduleEpoch("2027-01-02T09:00"));
        assertNull(AdsManagementService.scheduleEpoch(""));
        assertEquals(Long.valueOf(-1), AdsManagementService.scheduleEpoch("not-a-date"));
        long now = 1000000L;
        assertEquals("SCHEDULED", AdsManagementService.scheduleStatus("ACTIVE", now + 100, now + 200, now));
        assertEquals("RUNNING", AdsManagementService.scheduleStatus("ACTIVE", now - 100, now + 200, now));
        assertEquals("ENDED", AdsManagementService.scheduleStatus("ACTIVE", now - 200, now - 100, now));
        assertEquals("PAUSED", AdsManagementService.scheduleStatus("PAUSED", now + 100, now + 200, now));
    }

    @Test
    void datePresetWhitelistDefaultsToLast30() {
        assertEquals("last_7d", AdsManagementService.datePreset("last_7d"));
        assertEquals("last_30d", AdsManagementService.datePreset("hack"));
        assertEquals("last_30d", AdsManagementService.datePreset(null));
    }

    @Test
    void primaryResultPicksLeadWithoutDoubleCounting() throws Exception {
        com.fasterxml.jackson.databind.JsonNode actions = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                "[{\"action_type\":\"link_click\",\"value\":\"920\"},{\"action_type\":\"lead\",\"value\":\"173\"},{\"action_type\":\"post_engagement\",\"value\":\"500\"}]");
        Object[] result = AdsManagementService.primaryResult(actions);
        assertEquals(Long.valueOf(173), result[0]);
        assertEquals("lead", result[1]);
        assertEquals(Double.valueOf(1810.20 / 173), AdsManagementService.costPerResult("1810.20", 173));
        assertNull(AdsManagementService.costPerResult("10", 0));
        assertNull(AdsManagementService.primaryResult(null));
    }

    @Test
    void shopClicksLandingViewsAndOutboundDeriveFromInsights() throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        com.fasterxml.jackson.databind.JsonNode actions = mapper.readTree(
                "[{\"action_type\":\"link_click\",\"value\":\"246\"},{\"action_type\":\"landing_page_view\",\"value\":\"180\"}]");
        com.fasterxml.jackson.databind.JsonNode outbound = mapper.readTree(
                "[{\"action_type\":\"outbound_click\",\"value\":\"200\"}]");
        assertEquals(Long.valueOf(180), AdsManagementService.actionValue(actions, "landing_page_view"));
        assertEquals(Long.valueOf(200), AdsManagementService.outboundClicks(outbound));
        // Shop clicks = link clicks staying inside Meta = 246 - 200 outbound.
        assertEquals(Long.valueOf(46), AdsManagementService.shopClicks(actions, "246", outbound));
        // Never negative, and unknown when outbound data is missing.
        assertEquals(Long.valueOf(0), AdsManagementService.shopClicks(actions, "100", outbound));
        assertNull(AdsManagementService.shopClicks(actions, "246", null));
        assertNull(AdsManagementService.actionValue(actions, "purchase"));
    }

    @Test
    void wizardTargetingAndGoalsArePlainAndSafe() {
        java.util.Map<String, Object> body = new java.util.HashMap<String, Object>();
        body.put("location", "Puchong");
        body.put("ageMin", 25);
        body.put("ageMax", 44);
        body.put("gender", "female");
        body.put("placements", "facebook,instagram");
        String json = AdsManagementService.targetingJson(body, new com.fasterxml.jackson.databind.ObjectMapper());
        assertTrue(json.contains("Puchong, Malaysia"));
        assertTrue(json.contains("\"age_min\":25"));
        assertTrue(json.contains("\"genders\":[2]"));
        assertTrue(json.contains("instagram"));
        assertEquals("CONVERSATIONS", AdsManagementService.optimizationGoal("OUTCOME_LEADS", "WHATSAPP"));
        assertEquals("LINK_CLICKS", AdsManagementService.optimizationGoal("OUTCOME_TRAFFIC", "WEBSITE"));
        assertEquals("WHATSAPP_MESSAGE", AdsManagementService.ctaType("whatsapp_message"));
        assertEquals("LEARN_MORE", AdsManagementService.ctaType("hack"));
        assertEquals(18, AdsManagementService.clampAge(3, 18));
        assertEquals(65, AdsManagementService.clampAge(99, 65));
    }

    @Test
    void wizardValidationPerObjectiveDestination() {
        java.util.Map<String, Object> body = new java.util.HashMap<String, Object>();
        body.put("objective", "OUTCOME_LEADS");
        body.put("destination", "whatsapp");
        body.put("adText", "Promo");
        body.put("dailyBudget", 30);
        assertTrue(AdsManagementService.validateWizard(body).contains("WhatsApp number"));
        body.put("whatsapp", "+60 12-345 6789");
        assertNull(AdsManagementService.validateWizard(body));
        body.put("objective", "OUTCOME_SALES");
        body.put("destination", "page");
        assertTrue(AdsManagementService.validateWizard(body).contains("Sales ads"));
        body.put("destination", "leadform");
        body.put("objective", "OUTCOME_LEADS");
        assertTrue(AdsManagementService.validateWizard(body).contains("lead form"));
        body.put("leadFormId", "123");
        body.put("budgetType", "lifetime");
        assertTrue(AdsManagementService.validateWizard(body).contains("end date"));
    }

    @Test
    void chooseAccountMatchesPageNameNotFirstAccount() throws Exception {
        com.fasterxml.jackson.databind.JsonNode accounts = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                "[{\"id\":\"act_111\",\"name\":\"Advent Medical\",\"account_status\":1},"
                + "{\"id\":\"act_222\",\"name\":\"NUVO CLINIC\",\"account_status\":1}]");
        java.util.List<String> hints = java.util.Arrays.asList("Nuvo Clinic", "demo-clinic");
        // Regression: first account was an old client (Advent Medical 2018);
        // the Nuvo account must win by Page/company name match.
        assertEquals("act_222", AdsManagementService.chooseAccount(accounts, null, hints).path("id").asText());
        // Owner explicit choice wins, with or without act_ prefix.
        assertEquals("act_111", AdsManagementService.chooseAccount(accounts, "111", hints).path("id").asText());
        // Unknown requested id falls back to name match, never crashes.
        assertEquals("act_222", AdsManagementService.chooseAccount(accounts, "act_999", hints).path("id").asText());
        // No name match: first active account.
        com.fasterxml.jackson.databind.JsonNode other = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                "[{\"id\":\"act_1\",\"name\":\"Closed Shop\",\"account_status\":2},"
                + "{\"id\":\"act_2\",\"name\":\"Open Shop\",\"account_status\":1}]");
        assertEquals("act_2", AdsManagementService.chooseAccount(other, null, hints).path("id").asText());
        assertNull(AdsManagementService.chooseAccount(null, null, hints));
    }

    @Test
    void sampleCampaignsArePausedAndLabelled() {
        List<Map<String, Object>> rows = AdsManagementService.sampleCampaigns();
        assertFalse(rows.isEmpty());
        for (Map<String, Object> row : rows) {
            assertEquals("PAUSED", row.get("status"));
            assertEquals(Boolean.TRUE, row.get("sample"));
            assertFalse(String.valueOf(row.get("name")).startsWith("Sample"));
        }
    }
}
