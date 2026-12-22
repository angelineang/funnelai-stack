package com.clinicbot.repository;

import com.clinicbot.domain.WaCampaignRecipient;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WaCampaignRecipientRepository extends JpaRepository<WaCampaignRecipient, Long> {
    List<WaCampaignRecipient> findByCampaignIdOrderByIdAsc(Long campaignId);
    Optional<WaCampaignRecipient> findByIdAndCampaignId(Long id, Long campaignId);
    Optional<WaCampaignRecipient> findByWamid(String wamid);
    List<WaCampaignRecipient> findByTenantIdAndWaUserAndRepliedAtIsNullOrderByCreatedAtDesc(Long tenantId, String waUser);
    long countByCampaignIdAndStatus(Long campaignId, String status);
}
