package com.clinicbot.repository;

import com.clinicbot.domain.GeoCheck;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GeoCheckRepository extends JpaRepository<GeoCheck, Long> {
    List<GeoCheck> findByTenantIdOrderByCheckedAtDesc(Long tenantId);
}
