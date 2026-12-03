package com.clinicbot.repository;

import com.clinicbot.domain.CompanyModelKey;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CompanyModelKeyRepository extends JpaRepository<CompanyModelKey, Long> {
    Optional<CompanyModelKey> findByTenantIdAndProvider(Long tenantId, String provider);
}
