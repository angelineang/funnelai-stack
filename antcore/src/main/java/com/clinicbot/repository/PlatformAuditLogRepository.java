package com.clinicbot.repository;
import com.clinicbot.domain.PlatformAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
public interface PlatformAuditLogRepository extends JpaRepository<PlatformAuditLog, Long> {
    java.util.List<PlatformAuditLog> findByTenantIdOrderByCreatedAtDesc(Long tenantId, org.springframework.data.domain.Pageable pageable);
    java.util.Optional<PlatformAuditLog> findFirstByTenantIdAndActionOrderByCreatedAtDesc(Long tenantId, String action);
}
