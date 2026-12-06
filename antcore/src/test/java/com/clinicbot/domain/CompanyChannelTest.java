package com.clinicbot.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompanyChannelTest {

    @Test
    void aNameWithoutATokenIsNotConnected() {
        CompanyChannel row = new CompanyChannel();
        row.setAccountName("Demo Clinic Page");
        assertFalse(row.hasLogin());
        row.setAccessToken("page-token");
        assertTrue(row.hasLogin());
    }
}
