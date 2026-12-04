package com.clinicbot.service;

import com.clinicbot.domain.PortalUser;
import com.clinicbot.domain.Tenant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deactivating a company turns off that company's users.
 * darryllim and angelineang stay active. Another company is left alone.
 */
class CompanyUserCascadeTest {

    @Test
    void companyDeactivationIncludesOwnerAdminAndStaffOfThatCompany() {
        assertTrue(AdminDirectoryService.includedInCompanyDeactivation(user(1L, "owner@clinic.test", "owner"), 1L));
        assertTrue(AdminDirectoryService.includedInCompanyDeactivation(user(1L, "admin@clinic.test", "admin"), 1L));
        assertTrue(AdminDirectoryService.includedInCompanyDeactivation(user(1L, "staff@clinic.test", "staff"), 1L));
    }

    @Test
    void companyDeactivationSkipsWebsiteOwners() {
        assertFalse(AdminDirectoryService.includedInCompanyDeactivation(user(1L, "darryllim", "darryl"), 1L));
        assertFalse(AdminDirectoryService.includedInCompanyDeactivation(user(1L, "billing@antcore.ai", "darryllim"), 1L));
        assertFalse(AdminDirectoryService.includedInCompanyDeactivation(user(1L, "AngelineAng", "angie"), 1L));
        assertFalse(AdminDirectoryService.includedInCompanyDeactivation(user(1L, "accounts@antcore.ai", " angelineang "), 1L));
        assertTrue(AdminDirectoryService.includedInCompanyDeactivation(user(1L, "darryl", "darryl"), 1L));
    }

    @Test
    void companyDeactivationDoesNotTouchAnotherCompany() {
        assertFalse(AdminDirectoryService.includedInCompanyDeactivation(user(2L, "owner@other.test", "owner"), 1L));
        assertFalse(AdminDirectoryService.includedInCompanyDeactivation(user(1L, "owner@clinic.test", "owner"), 2L));
        assertFalse(AdminDirectoryService.includedInCompanyDeactivation(null, 1L));
        assertFalse(AdminDirectoryService.includedInCompanyDeactivation(user(1L, "owner@clinic.test", "owner"), null));
    }

    private static PortalUser user(Long companyId, String email, String username) {
        Tenant tenant = new Tenant();
        tenant.setId(companyId);
        PortalUser user = new PortalUser();
        user.setTenant(tenant);
        user.setEmail(email);
        user.setUsername(username);
        user.setActive(true);
        return user;
    }
}
