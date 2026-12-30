package com.clinicbot.repository;

import com.clinicbot.domain.BotEvalRun;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BotEvalRunRepository extends JpaRepository<BotEvalRun, Long> {
    List<BotEvalRun> findByTenantIdOrderByCreatedAtDesc(Long tenantId, Pageable pageable);
}
