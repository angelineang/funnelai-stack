package com.clinicbot.repository;
import com.clinicbot.domain.CannedReply;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface CannedReplyRepository extends JpaRepository<CannedReply, Long> {
    List<CannedReply> findByTenantIdOrderByTitleAsc(Long tenantId);
    Optional<CannedReply> findByIdAndTenantId(Long id, Long tenantId);
}
