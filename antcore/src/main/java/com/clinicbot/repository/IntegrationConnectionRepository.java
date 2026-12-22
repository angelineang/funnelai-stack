package com.clinicbot.repository;
import com.clinicbot.domain.IntegrationConnection;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List; import java.util.Optional;
public interface IntegrationConnectionRepository extends JpaRepository<IntegrationConnection, Long> {
    List<IntegrationConnection> findByTenantIdOrderByProviderAscIdAsc(Long tenantId);
    Optional<IntegrationConnection> findByIdAndTenantId(Long id, Long tenantId);
    List<IntegrationConnection> findByTenantIdAndProviderInAndEnabledTrue(Long tenantId, java.util.Collection<String> providers);
}
