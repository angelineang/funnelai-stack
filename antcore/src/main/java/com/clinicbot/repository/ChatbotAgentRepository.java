package com.clinicbot.repository;

import com.clinicbot.domain.ChatbotAgent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ChatbotAgentRepository extends JpaRepository<ChatbotAgent, Long> {
    List<ChatbotAgent> findByTenantIdOrderByIdDesc(Long tenantId);

    Optional<ChatbotAgent> findByIdAndTenantId(Long id, Long tenantId);
}
