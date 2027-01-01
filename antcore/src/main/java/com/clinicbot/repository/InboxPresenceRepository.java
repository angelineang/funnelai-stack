package com.clinicbot.repository;
import com.clinicbot.domain.InboxPresence;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
public interface InboxPresenceRepository extends JpaRepository<InboxPresence, Long> {
    Optional<InboxPresence> findByTenantIdAndWaUserAndUserId(Long tenantId, String waUser, Long userId);
    List<InboxPresence> findByTenantIdAndExpiresAtAfter(Long tenantId, Instant now);
    List<InboxPresence> findByTenantIdAndWaUserAndExpiresAtAfter(Long tenantId, String waUser, Instant now);
    void deleteByExpiresAtBefore(Instant now);
    void deleteByTenantIdAndWaUserAndUserId(Long tenantId, String waUser, Long userId);
}
