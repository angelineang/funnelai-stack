package com.clinicbot.repository;
import com.clinicbot.domain.WorkingHours;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant; import java.util.List;
public interface WorkingHoursRepository extends JpaRepository<WorkingHours, Long> {
 List<WorkingHours> findByTenantIdOrderByDayOfWeekAsc(Long tenantId);
}
