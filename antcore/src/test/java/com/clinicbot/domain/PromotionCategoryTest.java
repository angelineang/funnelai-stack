package com.clinicbot.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PromotionCategoryTest {

    @Test
    void blankIsGeneralAndUnknownIsRejected() {
        assertEquals(PromotionCategory.GENERAL, PromotionCategory.require(null));
        assertEquals(PromotionCategory.GENERAL, PromotionCategory.require("  "));
        assertEquals(PromotionCategory.STAMP, PromotionCategory.require("Stamp"));
        assertEquals(PromotionCategory.BIRTHDAY, PromotionCategory.require("birthday"));
        assertThrows(IllegalArgumentException.class, () -> PromotionCategory.require("clinic"));
    }

    @Test
    void olderRowsWithoutACategoryReadAsGeneral() {
        Promotion promo = new Promotion();
        assertEquals(PromotionCategory.GENERAL, promo.getCategory());
        promo.setCategory("other");
        assertEquals(PromotionCategory.OTHER, promo.getCategory());
    }
}
