package com.clinicbot.repository;

import com.clinicbot.domain.MarketplacePayment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MarketplacePaymentRepository extends JpaRepository<MarketplacePayment, Long> {
    List<MarketplacePayment> findByJobIdOrderByCreatedAtAsc(Long jobId);
    List<MarketplacePayment> findByExpertIdOrderByCreatedAtDesc(Long expertId);
    Optional<MarketplacePayment> findByStripeSessionId(String stripeSessionId);
}
