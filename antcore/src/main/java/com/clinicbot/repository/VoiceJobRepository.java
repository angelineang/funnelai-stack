package com.clinicbot.repository;

import com.clinicbot.domain.VoiceJob;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VoiceJobRepository extends JpaRepository<VoiceJob, Long> {
    List<VoiceJob> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
}
