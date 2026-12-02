package com.clinicbot.repository;

import com.clinicbot.domain.PortalRolePermission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PortalRolePermissionRepository extends JpaRepository<PortalRolePermission, Long> {
    List<PortalRolePermission> findByRoleId(Long roleId);
    Optional<PortalRolePermission> findByRoleIdAndPermissionId(Long roleId, Long permissionId);
}
