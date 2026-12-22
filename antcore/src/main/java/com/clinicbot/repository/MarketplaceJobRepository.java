package com.clinicbot.repository;

import com.clinicbot.domain.MarketplaceJob;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MarketplaceJobRepository extends JpaRepository<MarketplaceJob, Long> {
    List<MarketplaceJob> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<MarketplaceJob> findByExpertIdOrderByCreatedAtDesc(Long expertId);
    List<MarketplaceJob> findAllByOrderByCreatedAtDesc();
}
