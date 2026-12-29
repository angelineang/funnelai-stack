package com.clinicbot.controller;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import com.clinicbot.service.PortalAccessService;
import com.clinicbot.service.PortalAuthService;
import com.clinicbot.service.PortalForbiddenException;
import com.clinicbot.service.StatusService;
import com.clinicbot.service.SupportService;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Export & backup are superuser-only (Angeline, 2026-12-30), enforced at the API. */
class SupportExportGateTest {

    private Tenant tenant() {
        Tenant tenant = new Tenant();
        tenant.setId(7L);
        tenant.setCode("clinic-a");
        return tenant;
    }

    private SupportController controller(PortalAuthService auth, PortalAccessService access,
                                         SupportService support, Tenant tenant) {
        when(auth.requireTenant("Bearer t", "clinic-a")).thenReturn(tenant);
        return new SupportController(auth, access, support, mock(StatusService.class));
    }

    @Test
    void tenantOwnerAdminCannotExportOrSeeBackup() {
        Tenant tenant = tenant();
        PortalUser owner = new PortalUser();
        PortalAuthService auth = mock(PortalAuthService.class);
        when(auth.findSessionUser("Bearer t")).thenReturn(owner);
        PortalAccessService access = mock(PortalAccessService.class);
        when(access.isSuperuser(owner)).thenReturn(false);
        when(access.canManageUsers(owner)).thenReturn(true); // company owner/admin
        SupportService support = mock(SupportService.class);
        SupportController c = controller(auth, access, support, tenant);

        assertThrows(PortalForbiddenException.class, () -> c.export("Bearer t", "clinic-a", "all", "json"));
        assertThrows(PortalForbiddenException.class, () -> c.export("Bearer t", "clinic-a", "leads", "csv"));
        assertThrows(PortalForbiddenException.class, () -> c.backup("Bearer t", "clinic-a"));
        verify(support, never()).exportJson(tenant, "x", "all");

        when(support.listTickets(tenant, false, null)).thenReturn(Collections.emptyList());
        Map<String, Object> home = c.home("Bearer t", "clinic-a");
        assertFalse(home.containsKey("export"), "tenants get no export counts");
        assertFalse(home.containsKey("backup"), "tenants get no backup ops info");
    }

    @Test
    void staffCannotExport() {
        Tenant tenant = tenant();
        PortalUser staff = new PortalUser();
        PortalAuthService auth = mock(PortalAuthService.class);
        when(auth.findSessionUser("Bearer t")).thenReturn(staff);
        PortalAccessService access = mock(PortalAccessService.class);
        when(access.isSuperuser(staff)).thenReturn(false);
        when(access.canManageUsers(staff)).thenReturn(false);
        SupportController c = controller(auth, access, mock(SupportService.class), tenant);
        assertThrows(PortalForbiddenException.class, () -> c.export("Bearer t", "clinic-a", "all", "json"));
    }

    @Test
    void superuserCanExportAndSeeBackup() {
        Tenant tenant = tenant();
        PortalUser root = new PortalUser();
        PortalAuthService auth = mock(PortalAuthService.class);
        when(auth.findSessionUser("Bearer t")).thenReturn(root);
        when(auth.actorLabel("Bearer t")).thenReturn("angelineang");
        PortalAccessService access = mock(PortalAccessService.class);
        when(access.isSuperuser(root)).thenReturn(true);
        SupportService support = mock(SupportService.class);
        when(support.exportJson(tenant, "angelineang", "all")).thenReturn("{}");
        when(support.backupStatus(tenant)).thenReturn(Collections.<String, Object>singletonMap("schedule", "daily"));
        when(support.exportCounts(tenant)).thenReturn(Collections.<String, Object>singletonMap("counts", Collections.emptyMap()));
        when(support.listTickets(tenant, true, null)).thenReturn(Collections.emptyList());
        SupportController c = controller(auth, access, support, tenant);

        assertEquals(200, c.export("Bearer t", "clinic-a", "all", "json").getStatusCodeValue());
        assertEquals("daily", c.backup("Bearer t", "clinic-a").get("schedule"));
        Map<String, Object> home = c.home("Bearer t", "clinic-a");
        assertTrue(home.containsKey("export"));
        assertTrue(home.containsKey("backup"));
    }
}
