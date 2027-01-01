package com.clinicbot.repository;

import com.clinicbot.domain.WaCampaign;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WaCampaignRepository extends JpaRepository<WaCampaign, Long> {
    List<WaCampaign> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    Optional<WaCampaign> findByIdAndTenantId(Long id, Long tenantId);
    Optional<WaCampaign> findByTenantIdAndClientRequestId(Long tenantId, String clientRequestId);
    List<WaCampaign> findByStatusAndScheduledAtLessThanEqual(String status, Instant at);
    List<WaCampaign> findByTenantIdAndTemplateNameAndSentAtAfter(Long tenantId, String templateName, Instant after);
    List<WaCampaign> findByParentCampaignIdOrderByDripStepAsc(Long parentCampaignId);
    List<WaCampaign> findByStatusAndUpdatedAtLessThan(String status, Instant at);

    /**
     * Atomic status claim: exactly one scheduler instance wins a due
     * campaign, so overlapping sweeps or two app instances never send twice.
     * Returns 1 for the winner, 0 for everyone else.
     */
    @Modifying
    @Transactional
    @Query("update WaCampaign c set c.status = :to, c.updatedAt = :now "
            + "where c.id = :id and c.status = :from")
    int claimStatus(@Param("id") Long id, @Param("from") String from,
                    @Param("to") String to, @Param("now") Instant now);

    /**
     * Stale-send recovery claim: a campaign stuck in SENDING (crash after
     * claim, before dispatch) is re-driven once, by whichever instance
     * first moves updatedAt. Recipient rows make the re-drive idempotent.
     */
    @Modifying
    @Transactional
    @Query("update WaCampaign c set c.updatedAt = :now "
            + "where c.id = :id and c.status = :status and c.updatedAt = :expected")
    int claimStale(@Param("id") Long id, @Param("status") String status,
                   @Param("expected") Instant expected, @Param("now") Instant now);
}
