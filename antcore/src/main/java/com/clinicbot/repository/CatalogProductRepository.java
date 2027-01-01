package com.clinicbot.repository;

import com.clinicbot.domain.CatalogProduct;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CatalogProductRepository extends JpaRepository<CatalogProduct, Long> {
    List<CatalogProduct> findByTenantIdOrderByNameAsc(Long tenantId);
    Optional<CatalogProduct> findByIdAndTenantId(Long id, Long tenantId);
    Optional<CatalogProduct> findFirstByTenantIdAndSkuIgnoreCase(Long tenantId, String sku);
}
