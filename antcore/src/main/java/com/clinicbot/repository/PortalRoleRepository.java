package com.clinicbot.repository;

import com.clinicbot.domain.PortalRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PortalRoleRepository extends JpaRepository<PortalRole, Long> {
    Optional<PortalRole> findByTenantIdAndCode(Long tenantId, String code);
}
