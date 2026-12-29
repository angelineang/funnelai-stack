package com.clinicbot.repository;

import com.clinicbot.domain.SocialComment;
import com.clinicbot.domain.SocialCommentStatus;
import com.clinicbot.domain.SocialPlatform;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SocialCommentRepository extends JpaRepository<SocialComment, Long> {

    Optional<SocialComment> findByExternalCommentId(String externalCommentId);

    List<SocialComment> findByTenantIdOrderByCommentedAtDesc(Long tenantId, Pageable pageable);

    /** Infinite-scroll page: pending/failed first, then replied/skipped, newest first.
     *  Truly-empty legacy rows excluded in SQL so page sizes stay exact. */
    @Query("select c from SocialComment c where c.tenantId = :tenantId "
            + "and (:platform is null or c.platform = :platform) "
            + "and not ((c.authorId is null or trim(c.authorId) = '') "
            + "and (c.authorName is null or trim(c.authorName) = '') "
            + "and (c.message is null or trim(c.message) = '') "
            + "and (c.attachmentUrl is null or trim(c.attachmentUrl) = '')) "
            + "order by case when c.fromPage = false and c.replyStatus in "
            + "(com.clinicbot.domain.SocialCommentStatus.PENDING, com.clinicbot.domain.SocialCommentStatus.FAILED) "
            + "then 0 when c.fromPage = false then 1 else 2 end, c.commentedAt desc, c.id desc")
    Page<SocialComment> pageForTenant(@Param("tenantId") Long tenantId,
                                      @Param("platform") SocialPlatform platform, Pageable pageable);

    List<SocialComment> findByTenantIdAndReplyStatusOrderByCommentedAtAsc(Long tenantId, SocialCommentStatus replyStatus,
                                                                         Pageable pageable);

    /** One post's comment thread for the Social Publisher post pop-out,
     *  oldest first. Truly-empty legacy rows excluded like the comments page. */
    @Query("select c from SocialComment c where c.tenantId = :tenantId "
            + "and (:platform is null or c.platform = :platform) "
            + "and c.externalPostId = :externalPostId "
            + "and not ((c.authorId is null or trim(c.authorId) = '') "
            + "and (c.authorName is null or trim(c.authorName) = '') "
            + "and (c.message is null or trim(c.message) = '') "
            + "and (c.attachmentUrl is null or trim(c.attachmentUrl) = '')) "
            + "order by c.commentedAt asc, c.id asc")
    List<SocialComment> findForPost(@Param("tenantId") Long tenantId,
                                    @Param("platform") SocialPlatform platform,
                                    @Param("externalPostId") String externalPostId,
                                    Pageable pageable);

    Optional<SocialComment> findByIdAndTenantId(Long id, Long tenantId);

    List<SocialComment> findByTenantIdAndReplyStatusInOrderByCommentedAtAsc(
            Long tenantId, Collection<SocialCommentStatus> replyStatuses, Pageable pageable);

    @Query("select count(c) from SocialComment c where c.tenantId = :tenantId "
            + "and c.replyStatus = :replyStatus and c.fromPage = false "
            + "and not ((c.authorId is null or trim(c.authorId) = '') "
            + "and (c.authorName is null or trim(c.authorName) = '') "
            + "and (c.message is null or trim(c.message) = ''))")
    long countByTenantIdAndReplyStatusAndFromPageFalse(@Param("tenantId") Long tenantId,
                                                       @Param("replyStatus") SocialCommentStatus replyStatus);

    @Query("select count(c) from SocialComment c where c.tenantId = :tenantId "
            + "and c.platform = :platform and c.replyStatus = :replyStatus and c.fromPage = false "
            + "and not ((c.authorId is null or trim(c.authorId) = '') "
            + "and (c.authorName is null or trim(c.authorName) = '') "
            + "and (c.message is null or trim(c.message) = ''))")
    long countByTenantIdAndPlatformAndReplyStatusAndFromPageFalse(
            @Param("tenantId") Long tenantId, @Param("platform") SocialPlatform platform,
            @Param("replyStatus") SocialCommentStatus replyStatus);
}
