package com.clinicbot.repository;
import com.clinicbot.domain.SupportTicketAttachment;
import org.springframework.data.jpa.repository.JpaRepository;
public interface SupportTicketAttachmentRepository extends JpaRepository<SupportTicketAttachment, Long> {
    java.util.List<SupportTicketAttachment> findByTicketIdOrderByCreatedAtAsc(Long ticketId);
    java.util.Optional<SupportTicketAttachment> findByIdAndTicketId(Long id, Long ticketId);
}
