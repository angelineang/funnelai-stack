package com.clinicbot.repository;

import com.clinicbot.domain.AiEngineAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AiEngineAuditLogRepository extends JpaRepository<AiEngineAuditLog, Long> {
    List<AiEngineAuditLog> findByTenantIdOrderByCreatedAtDesc(Long tenantId,
                                                              org.springframework.data.domain.Pageable pageable);
}
