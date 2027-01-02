package com.clinicbot.repository;
import com.clinicbot.domain.CalendarCapacityOverride;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate; import java.util.List;
public interface CalendarCapacityOverrideRepository extends JpaRepository<CalendarCapacityOverride, Long> {
 List<CalendarCapacityOverride> findByTenantIdAndOverrideDateOrderByIdAsc(Long tenantId, LocalDate overrideDate);
 List<CalendarCapacityOverride> findByTenantIdOrderByOverrideDateAscIdAsc(Long tenantId);
}
