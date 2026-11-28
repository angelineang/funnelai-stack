package com.clinicbot.service;

import com.clinicbot.util.Keywords;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeywordsTest {

    @Test
    void wholeWordSueDoesNotMatchIssue() {
        assertFalse(Keywords.any("i have an issue choosing filler", "sue"));
        assertTrue(Keywords.any("i will sue the clinic", "sue"));
    }

    @Test
    void wholeWordPusDoesNotMatchCampus() {
        assertFalse(Keywords.any("near the campus clinic", "pus"));
        assertTrue(Keywords.any("there is pus after laser", "pus"));
    }

    @Test
    void multiWordPhraseMatches() {
        assertTrue(Keywords.any("can i get more discount please", "more discount"));
        assertFalse(Keywords.any("discount store nearby", "more discount"));
    }
}
