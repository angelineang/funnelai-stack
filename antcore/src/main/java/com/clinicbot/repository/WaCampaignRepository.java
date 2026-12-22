package com.clinicbot.repository;

import com.clinicbot.domain.WaCampaign;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WaCampaignRepository extends JpaRepository<WaCampaign, Long> {
    List<WaCampaign> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    Optional<WaCampaign> findByIdAndTenantId(Long id, Long tenantId);
    Optional<WaCampaign> findByTenantIdAndClientRequestId(Long tenantId, String clientRequestId);
    List<WaCampaign> findByStatusAndScheduledAtLessThanEqual(String status, Instant at);
    List<WaCampaign> findByTenantIdAndTemplateNameAndSentAtAfter(Long tenantId, String templateName, Instant after);
}
