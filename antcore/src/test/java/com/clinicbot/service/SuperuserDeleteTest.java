package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SuperuserDeleteTest {

    @Test
    void onlySuperuserMayDeleteInUserConfiguration() {
        assertTrue(AdminDirectoryService.superuserDeleteAllowed(true));
        assertFalse(AdminDirectoryService.superuserDeleteAllowed(false));
        assertEquals("Only a superuser can delete in User Configuration.",
                AdminDirectoryService.SUPERUSER_DELETE_ONLY);
    }
}
