package com.clinicbot.repository;

import com.clinicbot.domain.WaOptInRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WaOptInRecordRepository extends JpaRepository<WaOptInRecord, Long> {
    List<WaOptInRecord> findByTenantIdAndLeadIdOrderByCreatedAtDesc(Long tenantId, Long leadId);
    List<WaOptInRecord> findByTenantIdAndWaUserOrderByCreatedAtDesc(Long tenantId, String waUser);
}
