package com.clinicbot.repository;

import com.clinicbot.domain.CustomerMergeDismissal;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerMergeDismissalRepository extends JpaRepository<CustomerMergeDismissal, Long> {
    java.util.List<CustomerMergeDismissal> findByTenantId(Long tenantId);
}
