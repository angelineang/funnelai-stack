package com.clinicbot.repository;

import com.clinicbot.domain.GeneratedImage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface GeneratedImageRepository extends JpaRepository<GeneratedImage, Long> {
    List<GeneratedImage> findTop50ByTenantIdOrderByCreatedAtDesc(Long tenantId);

    long countByTenantIdAndCreatedAtGreaterThanEqual(Long tenantId, Instant from);

    GeneratedImage findByPublicToken(String publicToken);
}
