package com.clinicbot.service;

import com.clinicbot.domain.Promotion;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromotionTest {

    @Test
    void runsOnRequiresActiveAndDateWindow() {
        Promotion p = new Promotion();
        p.setActive(true);
        p.setStartsOn(LocalDate.of(2026, 11, 1));
        p.setEndsOn(LocalDate.of(2026, 11, 30));
        assertTrue(p.runsOn(LocalDate.of(2026, 11, 15)));
        assertFalse(p.runsOn(LocalDate.of(2026, 10, 31)));
        assertFalse(p.runsOn(LocalDate.of(2026, 12, 1)));
    }

    @Test
    void inactiveNeverRuns() {
        Promotion p = new Promotion();
        p.setActive(false);
        p.setStartsOn(LocalDate.of(2026, 1, 1));
        p.setEndsOn(LocalDate.of(2026, 12, 31));
        assertFalse(p.runsOn(LocalDate.of(2026, 6, 1)));
    }

    @Test
    void openEndedEndDateStillRuns() {
        Promotion p = new Promotion();
        p.setActive(true);
        p.setStartsOn(LocalDate.of(2026, 1, 1));
        p.setEndsOn(null);
        assertTrue(p.runsOn(LocalDate.of(2026, 11, 29)));
    }
}
