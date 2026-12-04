package com.clinicbot.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionDeleteTest {

    @Test
    void superuserPermissionIsTheExistingRole() {
        assertEquals("superuser", PortalAccessService.SUPERUSER);
        assertEquals("Superuser", PortalAccessService.SUPERUSER_NAME);
        assertTrue(AdminDirectoryService.protectedSuperuserPermission("superuser"));
        assertTrue(AdminDirectoryService.protectedSuperuserPermission(" Superuser "));
        assertFalse(AdminDirectoryService.protectedSuperuserPermission("owner"));
        assertFalse(AdminDirectoryService.protectedSuperuserPermission("admin"));
        assertFalse(AdminDirectoryService.protectedSuperuserPermission("staff"));
        assertFalse(AdminDirectoryService.protectedSuperuserPermission("billing"));
        assertFalse(AdminDirectoryService.protectedSuperuserPermission(null));
    }

    @Test
    void onlyTheSuperuserPermissionIsRefused() {
        assertEquals(
                AdminDirectoryService.SUPERUSER_PERMISSION_KEPT,
                AdminDirectoryService.permissionDeleteRefusal(Collections.singletonList("superuser")));
        assertEquals(
                AdminDirectoryService.SUPERUSER_PERMISSION_KEPT,
                "The Antcore superuser permission cannot be deleted.");
        assertNull(AdminDirectoryService.permissionDeleteRefusal(Arrays.asList("owner", "superuser", "staff")));
        assertEquals(Arrays.asList("owner", "staff"),
                AdminDirectoryService.permissionCodesToDelete(Arrays.asList("owner", "superuser", "staff")));
        assertEquals(Arrays.asList("admin", "billing"),
                AdminDirectoryService.permissionCodesToDelete(Arrays.asList("admin", "billing")));
        assertTrue(AdminDirectoryService.permissionCodesToDelete(Collections.singletonList("superuser")).isEmpty());
    }

    @Test
    void assignedUsersLoseTheRoleLinkAndKeepTheAccount() {
        assertTrue(AdminDirectoryService.permissionDeleteClearsRoleLink(true));
        assertFalse(AdminDirectoryService.permissionDeleteClearsRoleLink(false));
        assertFalse(AdminDirectoryService.permissionDeleteRemovesUser());
        assertFalse(AdminDirectoryService.permissionDeleteDeactivatesUser());
        assertFalse(PortalAccessService.assignOwnerToUserWithNoRole());
        assertFalse(PortalAccessService.grantEveryPageWhenNoRole());
    }

    @Test
    void clearedPermissionsStayClearedUntilTheRoleIsCreatedAgain() {
        assertTrue(PortalAccessService.restoreMissingPages(true, true, 0));
        assertTrue(PortalAccessService.restoreMissingPages(false, true, 3));
        assertFalse(PortalAccessService.restoreMissingPages(false, true, 0));
        assertFalse(PortalAccessService.restoreMissingPages(false, false, 0));
        assertFalse(PortalAccessService.restoreMissingPages(false, false, 2));
    }

    @Test
    void companyManagersStayInTheirCompanyAndStaffCannotManage() {
        assertTrue(PortalAccessService.canReachCompany(true, false));
        assertTrue(PortalAccessService.canReachCompany(false, true));
        assertFalse(PortalAccessService.canReachCompany(false, false));
        assertFalse(PortalAccessService.roleCanManageUsers(Arrays.asList("staff")));
        assertTrue(PortalAccessService.roleCanManageUsers(Arrays.asList("owner")));
        assertTrue(PortalAccessService.roleCanManageUsers(Arrays.asList("admin")));
    }
}
