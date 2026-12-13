package com.clinicbot.repository;

import com.clinicbot.domain.LoyaltyStamp;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;

public interface LoyaltyStampRepository extends JpaRepository<LoyaltyStamp, Long> {
    long countByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(Long tenantId, Instant start, Instant end);
}
