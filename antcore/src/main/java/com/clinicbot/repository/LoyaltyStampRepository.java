package com.clinicbot.repository;

import com.clinicbot.domain.LoyaltyStamp;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface LoyaltyStampRepository extends JpaRepository<LoyaltyStamp, Long> {
    long countByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(Long tenantId, Instant start, Instant end);
    java.util.List<LoyaltyStamp> findByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(Long tenantId, Instant start, Instant end);

    List<LoyaltyStamp> findByTenantIdAndWaUserOrderByCreatedAtDesc(Long tenantId, String waUser);
}
