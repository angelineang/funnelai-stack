package com.clinicbot.repository;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LeadRepository extends JpaRepository<Lead, Long> {
    Optional<Lead> findByTenantIdAndWaUser(Long tenantId, String waUser);
    List<Lead> findByWaUser(String waUser);
    List<Lead> findByTenantIdAndStatus(Long tenantId, LeadStatus status);
    List<Lead> findByTenantIdOrderByLastMessageAtDesc(Long tenantId);
}
