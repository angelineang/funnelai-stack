package com.clinicbot.repository;

import com.clinicbot.domain.CustomerCart;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CustomerCartRepository extends JpaRepository<CustomerCart, Long> {
    List<CustomerCart> findByTenantIdOrderByUpdatedAtDesc(Long tenantId);
    Optional<CustomerCart> findByIdAndTenantId(Long id, Long tenantId);
    Optional<CustomerCart> findFirstByTenantIdAndWaUserAndStatusOrderByUpdatedAtDesc(
            Long tenantId, String waUser, String status);
    List<CustomerCart> findByStatusAndUpdatedAtBefore(String status, Instant before);
}
