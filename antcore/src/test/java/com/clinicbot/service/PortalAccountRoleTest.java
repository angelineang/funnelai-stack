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
        assertFalse(PortalAccessService.roleCanManageUsers(Arrays.asList("superuser")));
        assertFalse(PortalAccessService.roleCanManageUsers(Collections.<String>emptyList()));
        assertTrue(PortalAccessService.staffCannotManageUsers(Arrays.asList("staff")));
        assertFalse(PortalAccessService.staffCannotManageUsers(Arrays.asList("staff", "admin")));
    }

    @Test
    void primaryRolePrefersOwnerThenAdminThenStaff() {
        assertEquals("owner", PortalAccessService.primaryAccountRole(Arrays.asList("staff", "admin", "owner")));
        assertEquals("admin", PortalAccessService.primaryAccountRole(Arrays.asList("staff", "admin")));
        assertEquals("staff", PortalAccessService.primaryAccountRole(Arrays.asList("staff")));
        assertEquals("owner", PortalAccessService.primaryAccountRole(Arrays.asList("superuser", "owner")));
        assertEquals("admin", PortalAccessService.primaryAccountRole(Arrays.asList("superuser", "admin")));
        assertEquals("superuser", PortalAccessService.primaryAccountRole(Arrays.asList("superuser")));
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

    @Test
    void superuserIsOnlyDarrylAndAngeline() {
        assertTrue(PortalAccessService.isSiteOwnerLogin("darryllim"));
        assertTrue(PortalAccessService.isSiteOwnerLogin("AngelineAng"));
        assertTrue(PortalAccessService.isSiteOwnerLogin(" darryllim "));
        assertFalse(PortalAccessService.isSiteOwnerLogin("rainelim"));
        assertFalse(PortalAccessService.isSiteOwnerLogin("billing@demo-clinic.local"));
        assertFalse(PortalAccessService.isSiteOwnerLogin("darryl"));
        assertFalse(PortalAccessService.isSiteOwnerLogin(null));
        assertTrue(PortalAccessService.isSuperuserCode("superuser"));
        assertTrue(PortalAccessService.isSuperuserCode(" Superuser "));
        assertFalse(PortalAccessService.isSuperuserCode("owner"));
        assertTrue(PortalAccessService.superuserAccess(Arrays.asList("superuser"), "darryllim", null));
        assertTrue(PortalAccessService.superuserAccess(Arrays.asList("owner", "superuser"), "someone@example.com", "angelineang"));
        assertFalse(PortalAccessService.superuserAccess(Arrays.asList("superuser"), "rainelim", "rainelim"));
        assertFalse(PortalAccessService.superuserAccess(Arrays.asList("owner"), "darryllim", "darryllim"));
        assertFalse(PortalAccessService.superuserAccess(Arrays.asList("admin"), "angelineang", null));
        assertFalse(PortalAccessService.superuserAccess(Arrays.asList("owner"), "billing@demo-clinic.local", null));
        assertTrue(PortalAccessService.managesUsers(Arrays.asList("owner"), "rainelim", null));
        assertTrue(PortalAccessService.managesUsers(Arrays.asList("admin"), "nuvo-admin", null));
        assertTrue(PortalAccessService.managesUsers(Arrays.asList("superuser"), "darryllim", null));
        assertFalse(PortalAccessService.managesUsers(Arrays.asList("superuser"), "rainelim", "rainelim"));
        assertFalse(PortalAccessService.managesUsers(Arrays.asList("staff"), "rainelim", null));
    }

    @Test
    void superuserMayDeleteAnotherCompanysOwner() {
        assertFalse(PortalAccessService.refusesUserDelete(true, false, false, true));
        assertFalse(PortalAccessService.refusesUserDelete(true, false, false, false));
        assertTrue(PortalAccessService.refusesUserDelete(true, true, false, true));
        assertTrue(PortalAccessService.refusesUserDelete(true, false, true, false));
        assertTrue(PortalAccessService.refusesUserDelete(false, false, false, true));
        assertFalse(PortalAccessService.refusesUserDelete(false, false, false, false));
        assertTrue(PortalAccessService.refusesUserDelete(false, true, false, false));
        assertTrue(PortalAccessService.refusesUserDelete(false, false, true, true));
    }

    @Test
    void companyTimesAreEditedBySuperuserOrThatCompanysOwnerOrAdmin() {
        assertTrue(PortalAccessService.canEditCompanyTimeouts(true, false, Arrays.asList("superuser")));
        assertTrue(PortalAccessService.canEditCompanyTimeouts(true, true, Arrays.asList("owner", "superuser")));
        assertTrue(PortalAccessService.canEditCompanyTimeouts(false, true, Arrays.asList("owner")));
        assertTrue(PortalAccessService.canEditCompanyTimeouts(false, true, Arrays.asList("admin")));
        assertFalse(PortalAccessService.canEditCompanyTimeouts(false, false, Arrays.asList("owner")));
        assertFalse(PortalAccessService.canEditCompanyTimeouts(false, false, Arrays.asList("admin")));
        assertFalse(PortalAccessService.canEditCompanyTimeouts(false, true, Arrays.asList("staff")));
        assertFalse(PortalAccessService.canEditCompanyTimeouts(false, true, Arrays.asList("superuser")));
        assertFalse(PortalAccessService.canEditCompanyTimeouts(false, false, Arrays.asList("superuser")));
    }

    @Test
    void onlyASuperuserMayOpenAnotherCompany() {
        assertTrue(PortalAccessService.canReachCompany(true, false));
        assertTrue(PortalAccessService.canReachCompany(true, true));
        assertTrue(PortalAccessService.canReachCompany(false, true));
        assertFalse(PortalAccessService.canReachCompany(false, false));
    }
}
