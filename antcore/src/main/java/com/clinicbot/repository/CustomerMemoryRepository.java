package com.clinicbot.repository;

import com.clinicbot.domain.CustomerMemory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerMemoryRepository extends JpaRepository<CustomerMemory, Long> {
    Optional<CustomerMemory> findByTenantIdAndWaUser(Long tenantId, String waUser);
    Optional<CustomerMemory> findFirstByTenantIdAndCustomerId(Long tenantId, Long customerId);
    /** All rows for one merged identity in one tenant (privacy delete/opt-out). */
    List<CustomerMemory> findByTenantIdAndCustomerId(Long tenantId, Long customerId);
}
