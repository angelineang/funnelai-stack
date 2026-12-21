package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoyaltyProgramsTest {

    @Test
    void aCompanyWithNoStampCardHasNoEvent() {
        assertTrue(LoyaltyPrograms.saved(null).isEmpty());
        assertTrue(LoyaltyPrograms.saved("").isEmpty());
        assertEquals(1, LoyaltyPrograms.read(null, null).size());
    }

    @Test
    void eachEventKeepsItsOwnStampGoal() {
        Map<String, Object> rejuran = new LinkedHashMap<String, Object>();
        rejuran.put("event", "Rejuran");
        rejuran.put("goal", "3");
        rejuran.put("promotionId", "12");
        rejuran.put("month", "2026-12");
        Map<String, Object> visit = new LinkedHashMap<String, Object>();
        visit.put("event", "Restaurant visiting");
        visit.put("goal", "10");
        visit.put("month", "2026-12");

        List<LoyaltyPrograms.Program> programs = LoyaltyPrograms.parseSave(Arrays.asList(rejuran, visit));
        String json = LoyaltyPrograms.write(programs);
        List<LoyaltyPrograms.Program> read = LoyaltyPrograms.read(json, null);

        assertEquals(2, read.size());
        assertEquals("Rejuran", read.get(0).event);
        assertEquals(3, read.get(0).goal);
        assertEquals("12", read.get(0).promotionId);
        assertEquals("Restaurant visiting", read.get(1).event);
        assertEquals(10, read.get(1).goal);
        assertFalse(read.get(0).id.equals(read.get(1).id));
    }

    @Test
    void aDecemberCollectionIsClosedInJanuary() {
        LoyaltyPrograms.Program program = new LoyaltyPrograms.Program();
        program.month = "2026-12";
        assertTrue(LoyaltyPrograms.openIn(program, "2026-12"));
        assertFalse(LoyaltyPrograms.openIn(program, "2027-01"));
        assertThrows(IllegalArgumentException.class, () -> LoyaltyPrograms.parseSave(Arrays.asList(badMonth())));
    }

    @Test
    void repeatedAddsOfOnePromotionCollapseToOneProgram() {
        Map<String, Object> first = new LinkedHashMap<String, Object>();
        first.put("event", "Skin Booster B2F1");
        first.put("promotionId", "42");
        Map<String, Object> again = new LinkedHashMap<String, Object>();
        again.put("event", "Skin Booster B2F1");
        again.put("promotionId", "42");
        again.put("goal", "2");

        // No client goal needed: the promotion configures it.
        List<LoyaltyPrograms.Program> programs = LoyaltyPrograms.parseSave(Arrays.asList(first, again, again));
        assertEquals(1, programs.size());
        assertEquals(1, LoyaltyPrograms.view(programs, "2026-12").size());
        assertEquals(1, LoyaltyPrograms.dedupe(programs).size());
    }

    private static Map<String, Object> badMonth() {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("event", "Rejuran");
        row.put("goal", "3");
        row.put("month", "December");
        return row;
    }
}
