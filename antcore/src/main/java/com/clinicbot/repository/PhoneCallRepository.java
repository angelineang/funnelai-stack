package com.clinicbot.repository;

import com.clinicbot.domain.PhoneCall;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;

public interface PhoneCallRepository extends JpaRepository<PhoneCall, Long> {
    long countByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(Long tenantId, Instant start, Instant end);
}
