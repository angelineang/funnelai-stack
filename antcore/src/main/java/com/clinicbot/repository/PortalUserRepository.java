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

    /** Whole username only. A shorter string is not a match. */
    @Query("select u from PortalUser u where u.username is not null and lower(u.username) = lower(:username)")
    Optional<PortalUser> findByUsernameIgnoreCase(@Param("username") String username);

    Optional<PortalUser> findBySessionToken(String sessionToken);
    java.util.List<PortalUser> findByTenant_Id(Long tenantId);
}
