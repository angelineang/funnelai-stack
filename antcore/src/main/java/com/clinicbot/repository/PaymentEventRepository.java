package com.clinicbot.repository;

import com.clinicbot.domain.PaymentEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaymentEventRepository extends JpaRepository<PaymentEvent, Long> {
    List<PaymentEvent> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
}
