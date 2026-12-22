package com.clinicbot.repository;

import com.clinicbot.domain.MarketplaceMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MarketplaceMessageRepository extends JpaRepository<MarketplaceMessage, Long> {
    List<MarketplaceMessage> findByJobIdOrderByCreatedAtAsc(Long jobId);
}
