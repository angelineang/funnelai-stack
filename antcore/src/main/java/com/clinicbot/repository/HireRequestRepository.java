package com.clinicbot.repository;

import com.clinicbot.domain.HireRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HireRequestRepository extends JpaRepository<HireRequest, Long> {
    List<HireRequest> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
}
