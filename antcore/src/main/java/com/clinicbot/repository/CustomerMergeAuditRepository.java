package com.clinicbot.repository;

import com.clinicbot.domain.CustomerMergeAudit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerMergeAuditRepository extends JpaRepository<CustomerMergeAudit, Long> {
    java.util.List<CustomerMergeAudit> findByTenantIdAndTargetCustomerIdAndUndoneAtIsNullOrderByIdDesc(Long tenantId, Long targetCustomerId);
}
