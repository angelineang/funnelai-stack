package com.clinicbot.repository;

import com.clinicbot.domain.PortalUserRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PortalUserRoleRepository extends JpaRepository<PortalUserRole, Long> {
    List<PortalUserRole> findByUserId(Long userId);
    Optional<PortalUserRole> findByUserIdAndRoleId(Long userId, Long roleId);
}
