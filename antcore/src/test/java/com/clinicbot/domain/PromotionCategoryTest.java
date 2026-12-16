package com.clinicbot.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    @Test
    void stampPromoKeepsACounterAndOtherCategoriesDoNot() {
        assertEquals(Integer.valueOf(10), PromotionCategory.stampGoal(PromotionCategory.STAMP, null));
        assertEquals(Integer.valueOf(8), PromotionCategory.stampGoal(PromotionCategory.STAMP, "8"));
        assertNull(PromotionCategory.stampGoal(PromotionCategory.GENERAL, "8"));
        assertNull(PromotionCategory.stampGoal(PromotionCategory.BIRTHDAY, "10"));
        assertThrows(IllegalArgumentException.class, () -> PromotionCategory.stampGoal(PromotionCategory.STAMP, "1"));
        assertThrows(IllegalArgumentException.class, () -> PromotionCategory.stampGoal(PromotionCategory.STAMP, "30"));
        assertThrows(IllegalArgumentException.class, () -> PromotionCategory.stampGoal(PromotionCategory.STAMP, "ten"));
    }
}
