package com.clinicbot.repository;

import com.clinicbot.domain.GeoCheck;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface GeoCheckRepository extends JpaRepository<GeoCheck, Long> {
    List<GeoCheck> findByTenantIdOrderByCheckedAtDesc(Long tenantId);

    /** Weekly You.com cache: latest check for the same query inside the window. */
    GeoCheck findFirstByTenantIdAndEngineAndQueryIgnoreCaseAndCheckedAtAfterOrderByCheckedAtDesc(
            Long tenantId, String engine, String query, Instant after);

    List<GeoCheck> findByTenantIdAndEngineAndCheckedAtGreaterThanEqualAndCheckedAtLessThan(
            Long tenantId, String engine, Instant from, Instant to);
}
