package com.clinicbot.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OrphanChatIdentityRunnerTest {

    @Test
    void statedNameExtractsCustomerName() {
        assertEquals("Darryl", OrphanChatIdentityRunner.statedName("I'm Darryl"));
        assertEquals("Darryl", OrphanChatIdentityRunner.statedName("I m Darryl"));
        assertEquals("Darryl Lim", OrphanChatIdentityRunner.statedName("Hi, my name is Darryl Lim"));
        assertNull(OrphanChatIdentityRunner.statedName("I interested on your nuvo clinic promo"));
        assertNull(OrphanChatIdentityRunner.statedName(null));
    }

    @Test
    void senderIdentityIsMandatory() {
        assertThrows(IllegalArgumentException.class,
                () -> com.clinicbot.service.CustomerMessageService.requireUserId(null));
        assertThrows(IllegalArgumentException.class,
                () -> com.clinicbot.service.CustomerMessageService.requireUserId("  "));
        assertEquals("60122", com.clinicbot.service.CustomerMessageService.requireUserId(" 60122 "));
    }
}
