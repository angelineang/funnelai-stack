package com.clinicbot.repository;

import com.clinicbot.domain.AutomationFlow;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AutomationFlowRepository extends JpaRepository<AutomationFlow, Long> {
    List<AutomationFlow> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<AutomationFlow> findByTenantIdAndEnabledTrueOrderByCreatedAtAsc(Long tenantId);
    Optional<AutomationFlow> findByIdAndTenantId(Long id, Long tenantId);
}
