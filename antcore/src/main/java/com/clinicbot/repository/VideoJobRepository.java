package com.clinicbot.repository;

import com.clinicbot.domain.VideoJob;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface VideoJobRepository extends JpaRepository<VideoJob, Long> {
    List<VideoJob> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    long countByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(Long tenantId, Instant start, Instant end);
    java.util.List<VideoJob> findByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(Long tenantId, Instant start, Instant end);
}
