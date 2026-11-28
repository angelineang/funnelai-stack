package com.clinicbot.repository;

import com.clinicbot.domain.Promotion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PromotionRepository extends JpaRepository<Promotion, Long> {
    List<Promotion> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    Optional<Promotion> findByIdAndTenantId(Long id, Long tenantId);
}
