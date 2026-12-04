package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A role can be edited only when no user in its company holds it.
 * Users of another company do not count.
 */
class RoleAssignedUsersTest {

    @Test
    void lockMessage() {
        assertEquals("This role has users assigned, so it cannot be edited.", AdminDirectoryService.ROLE_HAS_USERS);
    }

    @Test
    void noUsersLeavesTheRoleEditable() {
        assertEquals(0, AdminDirectoryService.usersHoldingRoleInCompany(7L, Collections.<Long>emptyList()));
        assertFalse(AdminDirectoryService.roleHasAssignedUsers(0));
    }

    @Test
    void oneUserInTheSameCompanyLocksTheRole() {
        assertEquals(1, AdminDirectoryService.usersHoldingRoleInCompany(7L, Collections.singletonList(7L)));
        assertEquals(2, AdminDirectoryService.usersHoldingRoleInCompany(7L, Arrays.asList(7L, 7L)));
        assertTrue(AdminDirectoryService.roleHasAssignedUsers(1));
    }

    @Test
    void usersInAnotherCompanyDoNotCount() {
        assertEquals(0, AdminDirectoryService.usersHoldingRoleInCompany(7L, Arrays.asList(8L, 9L, null)));
        assertEquals(1, AdminDirectoryService.usersHoldingRoleInCompany(7L, Arrays.asList(8L, 7L, 9L)));
        assertEquals(0, AdminDirectoryService.usersHoldingRoleInCompany(null, Collections.singletonList(7L)));
        assertEquals(0, AdminDirectoryService.usersHoldingRoleInCompany(7L, null));
        assertFalse(AdminDirectoryService.roleHasAssignedUsers(0));
    }
}
