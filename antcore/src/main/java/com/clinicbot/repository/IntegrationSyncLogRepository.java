package com.clinicbot.repository;
import com.clinicbot.domain.IntegrationSyncLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List; import java.util.Optional;
public interface IntegrationSyncLogRepository extends JpaRepository<IntegrationSyncLog, Long> {
    List<IntegrationSyncLog> findByTenantIdOrderByCreatedAtDesc(Long tenantId, Pageable pageable);
    Optional<IntegrationSyncLog> findByIdAndTenantId(Long id, Long tenantId);
    long countByTenantIdAndStatusAndCreatedAtGreaterThanEqual(Long tenantId, String status, java.time.Instant since);
    java.util.List<IntegrationSyncLog> findByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
            String status, java.time.Instant due, Pageable pageable);
    long countByTenantIdAndStatusAndNextRetryAtIsNotNull(Long tenantId, String status);
    long countByTenantIdAndStatusAndConnectionIdIsNotNullAndCreatedAtGreaterThanEqual(
            Long tenantId, String status, java.time.Instant since);
}
