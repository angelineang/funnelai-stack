package com.clinicbot.repository;
import com.clinicbot.domain.PublicApiKey;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List; import java.util.Optional;
public interface PublicApiKeyRepository extends JpaRepository<PublicApiKey, Long> {
    List<PublicApiKey> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    Optional<PublicApiKey> findByIdAndTenantId(Long id, Long tenantId);
    Optional<PublicApiKey> findByKeyHashAndRevokedAtIsNull(String keyHash);
}
