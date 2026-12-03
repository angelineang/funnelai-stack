package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalAccountRoleTest {

    @Test
    void ownerAndAdminManageUsersStaffDoesNot() {
        assertTrue(PortalAccessService.roleCanManageUsers(Arrays.asList("owner")));
        assertTrue(PortalAccessService.roleCanManageUsers(Arrays.asList("admin")));
        assertTrue(PortalAccessService.roleCanManageUsers(Arrays.asList("owner", "staff")));
        assertFalse(PortalAccessService.roleCanManageUsers(Arrays.asList("staff")));
        assertFalse(PortalAccessService.roleCanManageUsers(Collections.<String>emptyList()));
        assertTrue(PortalAccessService.staffCannotManageUsers(Arrays.asList("staff")));
        assertFalse(PortalAccessService.staffCannotManageUsers(Arrays.asList("staff", "admin")));
    }

    @Test
    void primaryRolePrefersOwnerThenAdminThenStaff() {
        assertEquals("owner", PortalAccessService.primaryAccountRole(Arrays.asList("staff", "admin", "owner")));
        assertEquals("admin", PortalAccessService.primaryAccountRole(Arrays.asList("staff", "admin")));
        assertEquals("staff", PortalAccessService.primaryAccountRole(Arrays.asList("staff")));
        assertEquals("", PortalAccessService.primaryAccountRole(Collections.<String>emptyList()));
    }

    @Test
    void deactivatingOrDeletingKeepsAnOwnerWhoCanSignIn() {
        assertTrue(PortalAccessService.blocksOwnerLoss(true, true, false, 1, 1));
        assertTrue(PortalAccessService.blocksOwnerLoss(true, true, false, 1, 2));
        assertTrue(PortalAccessService.blocksOwnerLoss(true, false, false, 0, 1));
        assertFalse(PortalAccessService.blocksOwnerLoss(true, true, true, 1, 1));
        assertFalse(PortalAccessService.blocksOwnerLoss(true, true, false, 2, 2));
        assertFalse(PortalAccessService.blocksOwnerLoss(true, false, false, 1, 2));
        assertFalse(PortalAccessService.blocksOwnerLoss(false, true, false, 1, 1));
    }

    @Test
    void lastOwnerCannotBeRemoved() {
        assertTrue(PortalAccessService.dropsLastOwner(true, "staff", true, 1));
        assertTrue(PortalAccessService.dropsLastOwner(true, "admin", true, 1));
        assertTrue(PortalAccessService.dropsLastOwner(true, "owner", false, 1));
        assertTrue(PortalAccessService.dropsLastOwner(true, null, false, 1));
        assertFalse(PortalAccessService.dropsLastOwner(true, "owner", true, 1));
        assertFalse(PortalAccessService.dropsLastOwner(true, "staff", true, 2));
        assertFalse(PortalAccessService.dropsLastOwner(false, "staff", true, 1));
    }
}
