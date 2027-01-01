package com.clinicbot.repository;

import com.clinicbot.domain.AutomationFlowRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface AutomationFlowRunRepository extends JpaRepository<AutomationFlowRun, Long> {
    List<AutomationFlowRun> findTop50ByTenantIdOrderByCreatedAtDesc(Long tenantId);
    boolean existsByTenantIdAndExternalMessageId(Long tenantId, String externalMessageId);
    boolean existsByFlowIdAndUserIdAndCreatedAtAfter(Long flowId, String userId, Instant after);
    long countByTenantId(Long tenantId);
}
