package com.clinicbot.repository;

import com.clinicbot.domain.FunnelEvent;
import com.clinicbot.domain.FunnelStep;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FunnelEventRepository extends JpaRepository<FunnelEvent, Long> {

    List<FunnelEvent> findByTenantIdOrderByCreatedAtDesc(Long tenantId);
    List<FunnelEvent> findByTenantIdAndStepOrderByCreatedAtDesc(Long tenantId, FunnelStep step);
    List<FunnelEvent> findByWaUser(String waUser);

    @Query("select e.step, count(e) from FunnelEvent e where e.tenantId = :tenantId group by e.step")
    List<Object[]> countByStep(@Param("tenantId") Long tenantId);

    long countByTenantIdAndStep(Long tenantId, FunnelStep step);

    /** Unique people per step: distinct waUser + anonymous (null waUser) events. */
    @Query("select e.step, count(distinct e.waUser), "
            + "sum(case when e.waUser is null then 1 else 0 end) "
            + "from FunnelEvent e where e.tenantId = :tenantId group by e.step")
    List<Object[]> countUniquePeopleByStep(@Param("tenantId") Long tenantId);
}
