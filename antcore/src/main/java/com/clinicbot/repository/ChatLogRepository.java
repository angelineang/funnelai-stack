package com.clinicbot.repository;

import com.clinicbot.domain.ChatLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;

public interface ChatLogRepository extends JpaRepository<ChatLog, Long> {
    /** Tenant-scoped lookup for the staff trace view; another tenant's id finds nothing. */
    java.util.Optional<ChatLog> findByIdAndTenantId(Long id, Long tenantId);
    List<ChatLog> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<ChatLog> findByTenantIdAndWaUserOrderByCreatedAtAsc(Long tenantId, String waUser);
    /** Newest page for one conversation (scroll-up loads older via idLessThan). */
    List<ChatLog> findByTenantIdAndWaUserOrderByIdDesc(Long tenantId, String waUser, Pageable pageable);
    List<ChatLog> findByTenantIdAndWaUserAndIdLessThanOrderByIdDesc(Long tenantId, String waUser, Long id, Pageable pageable);
    long countByTenantId(Long tenantId);
    boolean existsByTenantIdAndExternalId(Long tenantId, String externalId);
    java.util.Optional<ChatLog> findFirstByTenantIdAndExternalId(Long tenantId, String externalId);
    boolean existsByTenantIdAndOutboundExternalId(Long tenantId, String outboundExternalId);
    java.util.Optional<ChatLog> findFirstByOutboundExternalId(String outboundExternalId);
    java.util.Optional<ChatLog> findFirstByTenantIdAndWaUserAndQuestionAndAnswerOrderByIdDesc(
            Long tenantId, String waUser, String question, String answer);

    /** Same reply text already stored for this customer in the window: the
     *  sync-imported Page-sent copy of a bot/staff reply we already recorded
     *  (covers rows sent before outbound ids were stored). */
    @Query("select count(c) from ChatLog c where c.tenantId = ?1 and c.waUser = ?2 "
            + "and c.answer in ?3 and c.createdAt >= ?4 and c.createdAt <= ?5")
    long countIdenticalAnswerInWindow(Long tenantId, String waUser, java.util.Collection<String> answers,
                                      Instant from, Instant to);
    /** Recorded (non-imported) identical replies in window, oldest first. */
    @Query("select c from ChatLog c where c.tenantId = ?1 and c.waUser = ?2 "
            + "and c.answer in ?3 and c.createdAt >= ?4 and c.createdAt <= ?5 "
            + "and (c.outcome is null or (c.outcome <> 'imported' and c.outcome <> 'system')) "
            + "order by c.id asc")
    java.util.List<ChatLog> findIdenticalRecordedAnswersInWindow(Long tenantId, String waUser,
            java.util.Collection<String> answers, Instant from, Instant to);
    long countByTenantIdAndWaUser(Long tenantId, String waUser);
    boolean existsByTenantIdAndWaUser(Long tenantId, String waUser);

    /** Orphan rows written before identity capture was enforced (wa_user null/blank). */
    @Query("select c from ChatLog c where c.waUser is null or trim(c.waUser) = '' order by c.id asc")
    List<ChatLog> findOrphanIdentityRows();

    @Query("select c from ChatLog c where c.tenantId = ?1 and (c.waUser is null or trim(c.waUser) = '') order by c.id desc")
    List<ChatLog> findOrphansByTenantId(Long tenantId, Pageable pageable);

    @Query("select c from ChatLog c where c.tenantId = ?1 and c.id < ?2 and (c.waUser is null or trim(c.waUser) = '') order by c.id desc")
    List<ChatLog> findOrphansByTenantIdAndIdLessThan(Long tenantId, Long id, Pageable pageable);
    /** Newest bot replies that recorded a model, for route-score auto wins/losses. */
    List<ChatLog> findByTenantIdAndWaUserAndReplyModelIsNotNullAndCacheHitFalseOrderByIdDesc(
            Long tenantId, String waUser, Pageable pageable);
    long countByTenantIdAndCreatedAtGreaterThanEqual(Long tenantId, Instant createdAt);
    long countByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(Long tenantId, Instant start, Instant end);
    long countByTenantIdAndCreatedAtGreaterThanEqualAndCacheHit(Long tenantId, Instant createdAt, boolean cacheHit);

    List<ChatLog> findByTenantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
            Long tenantId, Instant start, Instant end);

    /** Null when this company has no chat rows in the window. */
    @Query("select sum(c.tokensUsed) from ChatLog c where c.tenantId = ?1 and c.createdAt >= ?2")
    Long sumTokensUsedSince(Long tenantId, Instant since);
}
