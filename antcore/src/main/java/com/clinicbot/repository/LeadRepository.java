package com.clinicbot.repository;

import com.clinicbot.domain.Lead;
import com.clinicbot.domain.LeadStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface LeadRepository extends JpaRepository<Lead, Long> {
    /** id, waUser, phone and channel only, for matching a phone number without loading every profile. */
    @Query("select l.id, l.waUser, l.phone, l.channel from Lead l where l.tenantId = :tenantId")
    List<Object[]> findContactsByTenantId(@Param("tenantId") Long tenantId);
    Optional<Lead> findByTenantIdAndWaUser(Long tenantId, String waUser);
    Optional<Lead> findByTenantIdAndWaBsuid(Long tenantId, String waBsuid);
    Optional<Lead> findByTenantIdAndWaUsernameIgnoreCase(Long tenantId, String waUsername);
    List<Lead> findByWaUser(String waUser);
    List<Lead> findByWaUserStartingWith(String waUserPrefix);
    List<Lead> findByTenantIdAndStatus(Long tenantId, LeadStatus status);
    List<Lead> findByTenantIdOrderByLastMessageAtDesc(Long tenantId);
    List<Lead> findByTenantIdAndCustomerId(Long tenantId, Long customerId);
    long countByTenantIdAndChannel(Long tenantId, String channel);
    java.util.Optional<Lead> findFirstByTenantIdAndChannelOrderByLastMessageAtDesc(Long tenantId, String channel);
    long countByTenantId(Long tenantId);
    long countByTenantIdAndWaOptInTrue(Long tenantId);
    /** Lead Ads form leads are stored with waUser key "fb-lead:{id}". */
    long countByTenantIdAndWaUserStartingWith(Long tenantId, String waUserPrefix);
    /** Human sessions still open — used to end idle handovers. */
    List<Lead> findByHandoverTrue();
    long countByTenantIdAndHandoverTrue(Long tenantId);
    List<Lead> findByCreatedAtGreaterThanEqualOrderByCreatedAtAsc(java.time.Instant from);
    List<Lead> findByHandoverTrueAndHandoverAtGreaterThanEqualOrderByHandoverAtAsc(java.time.Instant from);
}
