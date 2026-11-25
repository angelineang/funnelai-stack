package com.clinicbot.repository;

import com.clinicbot.domain.MarketplaceListing;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MarketplaceListingRepository extends JpaRepository<MarketplaceListing, Long> {
    long countByTenantId(Long tenantId);
    List<MarketplaceListing> findByTenantIdOrderByIdAsc(Long tenantId);
    Optional<MarketplaceListing> findByTenantIdAndCode(Long tenantId, String code);
}
