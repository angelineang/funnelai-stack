package com.clinicbot.repository;

import com.clinicbot.domain.LearningDigest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface LearningDigestRepository extends JpaRepository<LearningDigest, Long> {
    Optional<LearningDigest> findByTenantIdAndDigestDate(Long tenantId, String digestDate);
}
