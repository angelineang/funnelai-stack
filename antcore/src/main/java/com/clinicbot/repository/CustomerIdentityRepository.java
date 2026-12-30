package com.clinicbot.repository;

import com.clinicbot.domain.CustomerIdentity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerIdentityRepository extends JpaRepository<CustomerIdentity, Long> {
    java.util.List<CustomerIdentity> findByTenantId(Long tenantId);
}
