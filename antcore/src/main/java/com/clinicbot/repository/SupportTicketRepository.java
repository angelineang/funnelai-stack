package com.clinicbot.repository;
import com.clinicbot.domain.SupportTicket;
import org.springframework.data.jpa.repository.JpaRepository;
public interface SupportTicketRepository extends JpaRepository<SupportTicket, Long> {
    java.util.List<SupportTicket> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    java.util.List<SupportTicket> findAllByOrderByCreatedAtDesc();
    java.util.Optional<SupportTicket> findByIdAndTenantId(Long id, Long tenantId);
    long countByTenantIdAndStatusIn(Long tenantId, java.util.Collection<String> statuses);
    java.util.List<SupportTicket> findByStatusInOrderByCreatedAtAsc(java.util.Collection<String> statuses);
}
