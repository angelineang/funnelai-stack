package com.clinicbot.repository;

import com.clinicbot.domain.ChatLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;

public interface ChatLogRepository extends JpaRepository<ChatLog, Long> {
    List<ChatLog> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<ChatLog> findByTenantIdAndWaUserOrderByCreatedAtAsc(Long tenantId, String waUser);
    List<ChatLog> findByTenantIdAndWaUserAndIdLessThanOrderByIdDesc(Long tenantId, String waUser, Long id, Pageable pageable);
    /** Newest bot replies that recorded a model, for route-score auto wins/losses. */
    List<ChatLog> findByTenantIdAndWaUserAndReplyModelIsNotNullAndCacheHitFalseOrderByIdDesc(
            Long tenantId, String waUser, Pageable pageable);
    long countByTenantIdAndCreatedAtGreaterThanEqual(Long tenantId, Instant createdAt);
    long countByTenantIdAndCreatedAtGreaterThanEqualAndCacheHit(Long tenantId, Instant createdAt, boolean cacheHit);

    /** Null when this company has no chat rows in the window. */
    @Query("select sum(c.tokensUsed) from ChatLog c where c.tenantId = ?1 and c.createdAt >= ?2")
    Long sumTokensUsedSince(Long tenantId, Instant since);
}
