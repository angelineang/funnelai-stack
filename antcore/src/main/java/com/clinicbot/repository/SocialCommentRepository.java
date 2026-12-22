package com.clinicbot.repository;

import com.clinicbot.domain.SocialComment;
import com.clinicbot.domain.SocialCommentStatus;
import com.clinicbot.domain.SocialPlatform;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SocialCommentRepository extends JpaRepository<SocialComment, Long> {

    Optional<SocialComment> findByExternalCommentId(String externalCommentId);

    List<SocialComment> findByTenantIdOrderByCommentedAtDesc(Long tenantId, Pageable pageable);

    List<SocialComment> findByTenantIdAndReplyStatusOrderByCommentedAtAsc(Long tenantId, SocialCommentStatus replyStatus,
                                                                         Pageable pageable);

    Optional<SocialComment> findByIdAndTenantId(Long id, Long tenantId);

    long countByTenantIdAndReplyStatusAndFromPageFalse(Long tenantId, SocialCommentStatus replyStatus);

    long countByTenantIdAndPlatformAndReplyStatusAndFromPageFalse(
            Long tenantId, SocialPlatform platform, SocialCommentStatus replyStatus);
}
