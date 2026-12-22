package com.clinicbot.repository;
import com.clinicbot.domain.GoogleBusyBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant; import java.util.List;
public interface GoogleBusyBlockRepository extends JpaRepository<GoogleBusyBlock, Long> {
 List<GoogleBusyBlock> findByTenantIdAndEndAtAfterAndStartAtBefore(Long tenantId, Instant from, Instant to);
 void deleteByTenantId(Long tenantId);
}
