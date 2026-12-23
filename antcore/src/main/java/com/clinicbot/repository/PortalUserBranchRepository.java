package com.clinicbot.repository;

import com.clinicbot.domain.PortalUserBranch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PortalUserBranchRepository extends JpaRepository<PortalUserBranch, Long> {
    List<PortalUserBranch> findByUserId(Long userId);
    List<PortalUserBranch> findByTenantId(Long tenantId);
    List<PortalUserBranch> findByBranchId(Long branchId);
    Optional<PortalUserBranch> findByUserIdAndBranchId(Long userId, Long branchId);
    void deleteByUserIdAndTenantId(Long userId, Long tenantId);
    void deleteByBranchId(Long branchId);
}
