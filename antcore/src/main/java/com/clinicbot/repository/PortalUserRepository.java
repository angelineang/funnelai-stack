package com.clinicbot.repository;

import com.clinicbot.domain.PortalUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PortalUserRepository extends JpaRepository<PortalUser, Long> {
    Optional<PortalUser> findByEmailIgnoreCase(String email);
    Optional<PortalUser> findBySessionToken(String sessionToken);
    java.util.List<PortalUser> findByTenant_Id(Long tenantId);
}
