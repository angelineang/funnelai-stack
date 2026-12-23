package com.clinicbot.repository;

import com.clinicbot.domain.Branch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BranchRepository extends JpaRepository<Branch, Long> {
    List<Branch> findByTenantIdOrderByDefaultBranchDescNameAsc(Long tenantId);
    List<Branch> findByTenantIdAndActiveTrueOrderByDefaultBranchDescNameAsc(Long tenantId);
    Optional<Branch> findFirstByTenantIdAndDefaultBranchTrue(Long tenantId);
    Optional<Branch> findByTenantIdAndCodeIgnoreCase(Long tenantId, String code);
    Optional<Branch> findByIdAndTenantId(Long id, Long tenantId);
    long countByTenantId(Long tenantId);
}
