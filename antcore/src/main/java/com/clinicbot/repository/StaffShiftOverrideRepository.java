package com.clinicbot.repository;
import com.clinicbot.domain.StaffShiftOverride;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate; import java.util.List;
public interface StaffShiftOverrideRepository extends JpaRepository<StaffShiftOverride, Long> {
 List<StaffShiftOverride> findByTenantIdAndShiftDateBetweenOrderByShiftDateAscResourceIdAsc(Long tenantId, LocalDate from, LocalDate to);
 List<StaffShiftOverride> findByTenantIdAndShiftDateOrderByResourceIdAsc(Long tenantId, LocalDate shiftDate);
}
