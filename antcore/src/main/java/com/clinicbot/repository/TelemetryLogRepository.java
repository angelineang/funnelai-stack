package com.clinicbot.repository;

import com.clinicbot.domain.TelemetryLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TelemetryLogRepository extends JpaRepository<TelemetryLog, Long> {

    List<TelemetryLog> findByTenantIdOrderByCreatedAtDesc(Long tenantId, Pageable pageable);

    List<TelemetryLog> findByTenantCodeIgnoreCaseOrderByCreatedAtDesc(String tenantCode, Pageable pageable);
}
