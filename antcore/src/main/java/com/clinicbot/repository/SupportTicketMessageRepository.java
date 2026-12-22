package com.clinicbot.repository;
import com.clinicbot.domain.SupportTicketMessage;
import org.springframework.data.jpa.repository.JpaRepository;
public interface SupportTicketMessageRepository extends JpaRepository<SupportTicketMessage, Long> {
    java.util.List<SupportTicketMessage> findByTicketIdOrderByCreatedAtAsc(Long ticketId);
}
