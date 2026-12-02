package com.clinicbot.repository;

import com.clinicbot.domain.PortalPermission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PortalPermissionRepository extends JpaRepository<PortalPermission, Long> {
    Optional<PortalPermission> findByCode(String code);
}
