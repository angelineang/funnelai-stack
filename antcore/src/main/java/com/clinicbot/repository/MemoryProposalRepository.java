package com.clinicbot.repository;

import com.clinicbot.domain.MemoryProposal;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MemoryProposalRepository extends JpaRepository<MemoryProposal, Long> {
    Optional<MemoryProposal> findByTenantIdAndDedupeKey(Long tenantId, String dedupeKey);
    Optional<MemoryProposal> findByIdAndTenantId(Long id, Long tenantId);
    List<MemoryProposal> findByTenantIdAndScopeAndStatusOrderByCreatedAtAsc(
            Long tenantId, String scope, String status);
    List<MemoryProposal> findByTenantIdAndScopeAndWaUserAndStatusOrderByCreatedAtAsc(
            Long tenantId, String scope, String waUser, String status);
    List<MemoryProposal> findByTenantIdAndScopeAndCustomerIdAndStatusOrderByCreatedAtAsc(
            Long tenantId, String scope, Long customerId, String status);
    long countByTenantIdAndScopeAndStatus(Long tenantId, String scope, String status);
}
