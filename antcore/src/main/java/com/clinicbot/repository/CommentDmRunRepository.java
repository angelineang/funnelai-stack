package com.clinicbot.repository;

import com.clinicbot.domain.CommentDmRun;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CommentDmRunRepository extends JpaRepository<CommentDmRun, Long> {

    Optional<CommentDmRun> findByTenantIdAndExternalCommentId(Long tenantId, String externalCommentId);

    List<CommentDmRun> findByTenantIdOrderByCreatedAtDesc(Long tenantId, Pageable pageable);

    List<CommentDmRun> findByTenantIdAndRuleId(Long tenantId, Long ruleId);

    /** Automation DMs actually sent since {@code since} — the rate-limit window. */
    long countByTenantIdAndDmStatusAndDmSentAtGreaterThanEqual(
            Long tenantId, String dmStatus, Instant since);

    @Query("select distinct r.leadId from CommentDmRun r where r.tenantId = :tenantId "
            + "and r.ruleId = :ruleId and r.leadId is not null")
    List<Long> findLeadIdsByTenantIdAndRuleId(@Param("tenantId") Long tenantId,
                                              @Param("ruleId") Long ruleId);

    @Query("select distinct r.leadId from CommentDmRun r where r.tenantId = :tenantId "
            + "and r.leadId is not null")
    List<Long> findLeadIdsByTenantId(@Param("tenantId") Long tenantId);
}
