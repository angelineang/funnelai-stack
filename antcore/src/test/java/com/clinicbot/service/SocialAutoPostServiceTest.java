package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import com.clinicbot.domain.Tenant;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocialAutoPostServiceTest {

    @Test
    void campaignUsesLocalDate() {
        assertEquals("auto-post-2026-12-13", SocialAutoPostService.campaignFor(LocalDate.of(2026, 12, 13)));
    }

    @Test
    void parseDaysDefaultsToAll() {
        Set<Integer> days = SocialAutoPostService.parseDays(null);
        assertEquals(7, days.size());
        assertTrue(days.contains(Integer.valueOf(1)));
        assertTrue(days.contains(Integer.valueOf(7)));
    }

    @Test
    void postTimeUsesSavedHourAndMinute() {
        Tenant tenant = new Tenant();
        assertEquals(LocalTime.of(9, 0), SocialAutoPostService.postTimeFor(tenant));
        tenant.setSocialAutoPostHour(Integer.valueOf(18));
        tenant.setSocialAutoPostMinute(Integer.valueOf(30));
        assertEquals(LocalTime.of(18, 30), SocialAutoPostService.postTimeFor(tenant));
        assertFalse(SocialAutoPostService.isDue(LocalTime.of(18, 29), LocalTime.of(18, 30)));
        assertTrue(SocialAutoPostService.isDue(LocalTime.of(18, 30), LocalTime.of(18, 30)));
    }

    @Test
    void captionInstructionsIncludeOwnerContentDirection() {
        String instructions = SocialAutoPostService.captionInstructions("Promote beef lunch set, warm tone, in Chinese");
        assertTrue(instructions.contains("Promote beef lunch set"));
        assertEquals(SocialAutoPostService.captionInstructions("  "),
                SocialAutoPostService.captionInstructions(null));
    }

    @Test
    void parseDaysReadsCsv() {
        Set<Integer> days = SocialAutoPostService.parseDays("1,3,5");
        assertEquals(3, days.size());
        assertTrue(days.containsAll(Arrays.asList(Integer.valueOf(1), Integer.valueOf(3), Integer.valueOf(5))));
    }
}
