package com.clinicbot.service;

import com.clinicbot.domain.Tenant;
import com.clinicbot.util.TimeoutPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TimeoutPolicyTest {

    @Test
    void chatTimeoutDefaultsToFiveMinutes() {
        assertEquals(5, TimeoutPolicy.chatMinutes(null));
        assertEquals(5, TimeoutPolicy.chatMinutes(Integer.valueOf(0)));
        assertEquals(5, TimeoutPolicy.chatMinutes(Integer.valueOf(-3)));
        assertEquals(12, TimeoutPolicy.chatMinutes(Integer.valueOf(12)));
        assertEquals(5, TimeoutPolicy.requireChatMinutes(5));
    }

    @Test
    void chatTimeoutRejectsZeroAndAWeekPlusOne() {
        assertThrows(IllegalArgumentException.class, () -> TimeoutPolicy.requireChatMinutes(0));
        assertThrows(IllegalArgumentException.class, () -> TimeoutPolicy.requireChatMinutes(10081));
        assertEquals(1, TimeoutPolicy.requireChatMinutes(1));
        assertEquals(10080, TimeoutPolicy.requireChatMinutes(10080));
    }

    @Test
    void companyStoresChatTimeoutAndLoginKickout() {
        Tenant tenant = new Tenant();
        assertEquals(5, tenant.getChatSessionMinutes());
        assertEquals(10, tenant.getIdleMinutes());
        tenant.setChatSessionMinutes(12);
        tenant.setIdleMinutes(15);
        assertEquals(12, tenant.getChatSessionMinutes());
        assertEquals(15, tenant.getIdleMinutes());
        assertThrows(IllegalArgumentException.class, () -> tenant.setIdleMinutes(4));
        assertThrows(IllegalArgumentException.class, () -> tenant.setIdleMinutes(10081));
    }

    @Test
    void loginKickoutDefaultsToTenAndCannotBeUnderFive() {
        assertEquals(10, TimeoutPolicy.DEFAULT_IDLE_MINUTES);
        assertEquals(5, TimeoutPolicy.idleMinutes(0));
        assertEquals(5, TimeoutPolicy.idleMinutes(4));
        assertEquals(10, TimeoutPolicy.idleMinutes(10));
        assertEquals(15, TimeoutPolicy.idleMinutes(15));
        assertEquals(5, TimeoutPolicy.requireIdleMinutes(5));
        assertEquals(10, TimeoutPolicy.requireIdleMinutes(10));
        assertThrows(IllegalArgumentException.class, () -> TimeoutPolicy.requireIdleMinutes(4));
        assertThrows(IllegalArgumentException.class, () -> TimeoutPolicy.requireIdleMinutes(0));
    }

    @Test
    void minutesMustBeAWholeNumber() {
        assertEquals(5, TimeoutPolicy.wholeNumber(Integer.valueOf(5)));
        assertEquals(12, TimeoutPolicy.wholeNumber(" 12 "));
        assertThrows(IllegalArgumentException.class, () -> TimeoutPolicy.wholeNumber(Double.valueOf(5.5d)));
        assertThrows(IllegalArgumentException.class, () -> TimeoutPolicy.wholeNumber(""));
        assertThrows(IllegalArgumentException.class, () -> TimeoutPolicy.wholeNumber(null));
    }
}
