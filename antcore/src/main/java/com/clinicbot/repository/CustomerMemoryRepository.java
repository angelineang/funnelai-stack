package com.clinicbot.repository;

import com.clinicbot.domain.CustomerMemory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CustomerMemoryRepository extends JpaRepository<CustomerMemory, Long> {
    Optional<CustomerMemory> findByTenantIdAndWaUser(Long tenantId, String waUser);
    Optional<CustomerMemory> findFirstByTenantIdAndCustomerId(Long tenantId, Long customerId);
}
