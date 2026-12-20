package com.clinicbot.repository;

import com.clinicbot.domain.PendingAction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PendingActionRepository extends JpaRepository<PendingAction, Long> {
    Optional<PendingAction> findFirstByTenantIdAndWaUserAndStatusOrderByIdDesc(
            Long tenantId, String waUser, String status);
}
