package com.clinicbot.repository;

import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.SocialPostStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SocialPostRepository extends JpaRepository<SocialPost, Long> {
    List<SocialPost> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    Page<SocialPost> findByTenantIdOrderByCreatedAtDesc(Long tenantId, Pageable pageable);
    long countByTenantId(Long tenantId);
    Optional<SocialPost> findByTenantIdAndExternalPostId(Long tenantId, String externalPostId);
    List<SocialPost> findByTenantIdAndPlatformAndPostedAtGreaterThanEqualOrderByPostedAtDesc(
            Long tenantId, SocialPlatform platform, Instant postedAt);
    List<SocialPost> findByStatusAndScheduledAtLessThanEqual(SocialPostStatus status, Instant when);

    boolean existsByTenantIdAndUtmCampaign(Long tenantId, String utmCampaign);
    long countByTenantIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThan(Long tenantId, Instant start, Instant end);
    java.util.List<SocialPost> findByTenantIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThanOrderByScheduledAtAsc(Long tenantId, Instant start, Instant end);

    @Query("select p.platform, count(p) from SocialPost p where p.tenantId = :tenantId group by p.platform")
    List<Object[]> countByPlatform(@Param("tenantId") Long tenantId);
}
