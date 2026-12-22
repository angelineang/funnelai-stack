package com.clinicbot.repository;
import com.clinicbot.domain.CalendarBlackout;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant; import java.util.List;
public interface CalendarBlackoutRepository extends JpaRepository<CalendarBlackout, Long> {
 List<CalendarBlackout> findByTenantIdOrderByStartAtAsc(Long tenantId);
}
