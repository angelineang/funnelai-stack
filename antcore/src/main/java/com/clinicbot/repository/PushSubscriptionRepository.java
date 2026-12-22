package com.clinicbot.repository;

import com.clinicbot.domain.PushSubscription;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, Long> {
    Optional<PushSubscription> findByEndpoint(String endpoint);
    List<PushSubscription> findByTenantId(Long tenantId);
    List<PushSubscription> findByUserId(Long userId);
    long countByUserId(Long userId);
}
