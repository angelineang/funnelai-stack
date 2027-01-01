package com.clinicbot.repository;

import com.clinicbot.domain.RecoverySend;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RecoverySendRepository extends JpaRepository<RecoverySend, Long> {
    Optional<RecoverySend> findByTenantIdAndKindAndSourceKey(Long tenantId, String kind, String sourceKey);
    List<RecoverySend> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    long countByTenantIdAndKindAndStatusAndSentAtGreaterThanEqual(
            Long tenantId, String kind, String status, Instant from);
}
