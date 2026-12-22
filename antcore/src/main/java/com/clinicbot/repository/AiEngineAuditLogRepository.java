package com.clinicbot.repository;

import com.clinicbot.domain.AiEngineAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AiEngineAuditLogRepository extends JpaRepository<AiEngineAuditLog, Long> {
}
