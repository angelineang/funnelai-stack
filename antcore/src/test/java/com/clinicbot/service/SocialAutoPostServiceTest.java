package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    void parseDaysReadsCsv() {
        Set<Integer> days = SocialAutoPostService.parseDays("1,3,5");
        assertEquals(3, days.size());
        assertTrue(days.containsAll(Arrays.asList(Integer.valueOf(1), Integer.valueOf(3), Integer.valueOf(5))));
    }
}
