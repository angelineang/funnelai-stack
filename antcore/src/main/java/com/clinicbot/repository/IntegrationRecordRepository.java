package com.clinicbot.repository;
import com.clinicbot.domain.IntegrationRecord;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List; import java.util.Optional;
public interface IntegrationRecordRepository extends JpaRepository<IntegrationRecord, Long> {
    Optional<IntegrationRecord> findByTenantIdAndProviderAndKindAndExternalId(Long tenantId, String provider, String kind, String externalId);
    List<IntegrationRecord> findByTenantIdOrderBySyncedAtDesc(Long tenantId, Pageable pageable);
    long countByTenantIdAndProviderAndKind(Long tenantId, String provider, String kind);
}
