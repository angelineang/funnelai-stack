package com.clinicbot.repository;

import com.clinicbot.domain.WaCampaignRecipient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface WaCampaignRecipientRepository extends JpaRepository<WaCampaignRecipient, Long> {
    List<WaCampaignRecipient> findByCampaignIdOrderByIdAsc(Long campaignId);
    Optional<WaCampaignRecipient> findByIdAndCampaignId(Long id, Long campaignId);
    Optional<WaCampaignRecipient> findByWamid(String wamid);
    List<WaCampaignRecipient> findByTenantIdAndWaUserAndRepliedAtIsNullOrderByCreatedAtDesc(Long tenantId, String waUser);
    long countByCampaignIdAndStatus(Long campaignId, String status);

    /** Atomic per-recipient claim (QUEUED -> SENDING): one sender only. */
    @Modifying
    @Transactional
    @Query("update WaCampaignRecipient r set r.status = :to "
            + "where r.id = :id and r.status = :from")
    int claimRecipient(@Param("id") Long id, @Param("from") String from, @Param("to") String to);
}
