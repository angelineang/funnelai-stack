package com.clinicbot.repository;

import com.clinicbot.domain.ChatLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatLogRepository extends JpaRepository<ChatLog, Long> {
    List<ChatLog> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<ChatLog> findByTenantIdAndWaUserOrderByCreatedAtAsc(Long tenantId, String waUser);
}
