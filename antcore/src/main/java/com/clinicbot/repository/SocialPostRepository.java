package com.clinicbot.repository;

import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.SocialPostStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface SocialPostRepository extends JpaRepository<SocialPost, Long> {
    List<SocialPost> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<SocialPost> findByStatusAndScheduledAtLessThanEqual(SocialPostStatus status, Instant when);
}
