package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FollowUpSearchTest {

    @Test
    void ordinaryQuestionStaysOnOneSearch() {
        assertFalse(FollowUpSearch.needsPlanner("What time do you open?"));
        assertFalse(FollowUpSearch.needsPlanner("Where is the clinic?"));
    }

    @Test
    void suggestionComparisonAndPriceNeedASecondLookup() {
        assertTrue(FollowUpSearch.needsPlanner("Something for my dark spots, not too expensive"));
        assertTrue(FollowUpSearch.needsPlanner("Which is better, hydrafacial or pico laser?"));
        assertTrue(FollowUpSearch.needsPlanner("比较这两个价格"));
        assertTrue(FollowUpSearch.needsPlanner("How much is hydrafacial?"));
        assertTrue(FollowUpSearch.needsPlanner("How much the price for all?"));
    }

    @Test
    void noneAndTheOriginalQuestionAddNoSearch() {
        assertEquals(Collections.emptyList(), FollowUpSearch.queries("NONE", "compare prices"));
        assertEquals(Collections.emptyList(), FollowUpSearch.queries("compare prices", "compare prices"));
    }

    @Test
    void atMostTwoQueriesAreKept() {
        assertEquals(Arrays.asList("hydrafacial price", "pico laser price"),
                FollowUpSearch.queries("1. hydrafacial price\n- pico laser price\nchemical peel price",
                        "something for dark spots"));
    }
}
