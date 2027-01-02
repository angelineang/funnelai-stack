package com.clinicbot.repository;

import com.clinicbot.domain.WaCampaignRecipient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WaCampaignRecipientRepository extends JpaRepository<WaCampaignRecipient, Long> {
    List<WaCampaignRecipient> findByCampaignIdOrderByIdAsc(Long campaignId);
    Optional<WaCampaignRecipient> findByIdAndCampaignId(Long id, Long campaignId);
    Optional<WaCampaignRecipient> findByWamid(String wamid);
    List<WaCampaignRecipient> findByTenantIdAndWaUserAndRepliedAtIsNullOrderByCreatedAtDesc(Long tenantId, String waUser);
    long countByCampaignIdAndStatus(Long campaignId, String status);

    /** Unique customers messaged in the rolling 24h window (Meta messaging tier). */
    @Query("select count(distinct r.waUser) from WaCampaignRecipient r "
            + "where r.tenantId = :tenantId and r.sentAt >= :since")
    long countUniqueSentSince(@Param("tenantId") Long tenantId, @Param("since") Instant since);

    /** Campaigns already sent to one contact since a cutoff (frequency cap). */
    @Query("select count(r) from WaCampaignRecipient r where r.tenantId = :tenantId "
            + "and r.waUser = :waUser and r.sentAt >= :since and r.campaignId <> :campaignId")
    long countSentToContactSince(@Param("tenantId") Long tenantId, @Param("waUser") String waUser,
                                 @Param("since") Instant since, @Param("campaignId") Long campaignId);

    /** Atomic per-recipient claim (QUEUED -> SENDING): one sender only. */
    @Modifying
    @Transactional
    @Query("update WaCampaignRecipient r set r.status = :to "
            + "where r.id = :id and r.status = :from")
    int claimRecipient(@Param("id") Long id, @Param("from") String from, @Param("to") String to);
}
