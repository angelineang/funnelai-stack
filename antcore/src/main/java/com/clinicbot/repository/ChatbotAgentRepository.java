package com.clinicbot.repository;

import com.clinicbot.domain.ChatbotAgent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatbotAgentRepository extends JpaRepository<ChatbotAgent, Long> {
    List<ChatbotAgent> findByTenantIdOrderByIdDesc(Long tenantId);
}
