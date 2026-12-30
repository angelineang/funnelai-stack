package com.clinicbot.repository;

import com.clinicbot.domain.AiReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AiReportRepository extends JpaRepository<AiReport, Long> {
    List<AiReport> findByTenantIdOrderByCreatedAtDesc(Long tenantId);

    Optional<AiReport> findByIdAndTenantId(Long id, Long tenantId);

    boolean existsByTenantIdAndGeneratedByAndCreatedAtAfter(Long tenantId, String generatedBy, Instant after);
}
