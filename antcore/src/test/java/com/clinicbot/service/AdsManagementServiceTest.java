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
    void sampleCampaignsArePausedAndLabelled() {
        List<Map<String, Object>> rows = AdsManagementService.sampleCampaigns();
        assertFalse(rows.isEmpty());
        for (Map<String, Object> row : rows) {
            assertEquals("PAUSED", row.get("status"));
            assertEquals(Boolean.TRUE, row.get("sample"));
            assertTrue(String.valueOf(row.get("name")).startsWith("Sample"));
        }
    }
}
