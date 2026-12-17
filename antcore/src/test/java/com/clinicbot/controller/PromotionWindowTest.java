package com.clinicbot.controller;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PromotionWindowTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 17);

    @Test
    void startDateIsRequiredAndEndMayBeBlank() {
        assertThrows(IllegalArgumentException.class, () -> ConversationController.requireFutureWindow(null, null, TODAY));
        assertDoesNotThrow(() -> ConversationController.requireFutureWindow(
                LocalDate.of(2026, 12, 18), null, TODAY));
    }

    @Test
    void scheduledDatesMustBeFutureAndEndAfterStart() {
        assertDoesNotThrow(() -> ConversationController.requireFutureWindow(
                LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 20), TODAY));
        assertThrows(IllegalArgumentException.class, () -> ConversationController.requireFutureWindow(
                TODAY, LocalDate.of(2026, 12, 20), TODAY));
        assertThrows(IllegalArgumentException.class, () -> ConversationController.requireFutureWindow(
                LocalDate.of(2026, 12, 18), TODAY, TODAY));
        assertThrows(IllegalArgumentException.class, () -> ConversationController.requireFutureWindow(
                LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 18), TODAY));
        assertThrows(IllegalArgumentException.class, () -> ConversationController.requireFutureWindow(
                LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 19), TODAY));
    }
}
