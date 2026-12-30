package com.clinicbot.repository;

import com.clinicbot.domain.TenantMemory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TenantMemoryRepository extends JpaRepository<TenantMemory, Long> {
    /** Tenant pre-filter first: retrieval never scans another tenant's memory. */
    List<TenantMemory> findByTenantIdAndStatusOrderByUpdatedAtDesc(Long tenantId, String status);
    List<TenantMemory> findByTenantIdOrderByUpdatedAtDesc(Long tenantId);
    Optional<TenantMemory> findByIdAndTenantId(Long id, Long tenantId);
    Optional<TenantMemory> findFirstByTenantIdAndTopicKeyAndStatusOrderByVersionNoDesc(
            Long tenantId, String topicKey, String status);
    List<TenantMemory> findByTenantIdAndTopicKeyOrderByVersionNoDesc(Long tenantId, String topicKey);
    long countByTenantIdAndStatus(Long tenantId, String status);
}
