package com.clinicbot.repository;

import com.clinicbot.domain.PortalUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PortalUserRepository extends JpaRepository<PortalUser, Long> {
    /** Whole email only. A shorter string is not a match. */
    @Query("select u from PortalUser u where lower(u.email) = lower(:email)")
    Optional<PortalUser> findByEmailIgnoreCase(@Param("email") String email);

    /** Whole Google address only. A shorter string is not a match. */
    @Query("select u from PortalUser u where u.googleEmail is not null and lower(u.googleEmail) = lower(:email)")
    Optional<PortalUser> findByGoogleEmailIgnoreCase(@Param("email") String email);

    /** Whole username only. A shorter string is not a match. */
    @Query("select u from PortalUser u where u.username is not null and lower(u.username) = lower(:username)")
    Optional<PortalUser> findByUsernameIgnoreCase(@Param("username") String username);

    /** Tenant id for that sign-in. Loaded in the query so the company can be read after the session closes. */
    @Query("select u.tenant.id from PortalUser u where u.username is not null and lower(u.username) = lower(:username)")
    Optional<Long> findTenantIdByUsernameIgnoreCase(@Param("username") String username);

    Optional<PortalUser> findBySessionToken(String sessionToken);

    Optional<PortalUser> findByPasswordResetHash(String passwordResetHash);
    java.util.List<PortalUser> findByTenant_Id(Long tenantId);
}
