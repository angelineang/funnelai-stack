package com.clinicbot.repository;

import com.clinicbot.domain.Promotion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PromotionRepository extends JpaRepository<Promotion, Long> {
    List<Promotion> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    Optional<Promotion> findByIdAndTenantId(Long id, Long tenantId);
    @Query("select count(p), coalesce(max(p.id),0) from Promotion p where p.tenantId = :tenantId")
    List<Object[]> countAndMaxId(@Param("tenantId") Long tenantId);
}
