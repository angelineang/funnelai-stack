package com.clinicbot.repository;

import com.clinicbot.domain.VideoJob;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VideoJobRepository extends JpaRepository<VideoJob, Long> {
    List<VideoJob> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
}
