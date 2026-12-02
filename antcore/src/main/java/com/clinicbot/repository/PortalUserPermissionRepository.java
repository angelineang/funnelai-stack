package com.clinicbot.repository;

import com.clinicbot.domain.PortalUserPermission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PortalUserPermissionRepository extends JpaRepository<PortalUserPermission, Long> {
    List<PortalUserPermission> findByUserId(Long userId);
}
