package com.clinicbot.repository;

import com.clinicbot.domain.CustomerPayment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerPaymentRepository extends JpaRepository<CustomerPayment, Long> {
    List<CustomerPayment> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<CustomerPayment> findByTenantIdAndLeadIdOrderByCreatedAtDesc(Long tenantId, Long leadId);
    List<CustomerPayment> findByTenantIdAndWaUserOrderByCreatedAtDesc(Long tenantId, String waUser);
    Optional<CustomerPayment> findByIdAndTenantId(Long id, Long tenantId);
    java.util.List<CustomerPayment> findByStatusAndPaidAtGreaterThanEqualOrderByPaidAtAsc(String status, java.time.Instant from);
    Optional<CustomerPayment> findFirstByStripeSessionId(String stripeSessionId);
    Optional<CustomerPayment> findFirstByStripePaymentIntentId(String stripePaymentIntentId);
}
