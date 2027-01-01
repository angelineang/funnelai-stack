package com.clinicbot.repository;
import com.clinicbot.domain.InboxAssignmentAudit;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;
public interface InboxAssignmentAuditRepository extends JpaRepository<InboxAssignmentAudit, Long> {
    List<InboxAssignmentAudit> findByTenantIdAndWaUserOrderByCreatedAtDesc(Long tenantId, String waUser);
    List<InboxAssignmentAudit> findByTenantIdAndActionAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(Long tenantId, String action, Instant from);
}
