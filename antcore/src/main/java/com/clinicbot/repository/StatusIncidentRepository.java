package com.clinicbot.repository;
import com.clinicbot.domain.StatusIncident;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StatusIncidentRepository extends JpaRepository<StatusIncident, Long> {
    java.util.List<StatusIncident> findTop50ByOrderByStartedAtDesc();
    java.util.List<StatusIncident> findByStatusNotOrderByStartedAtDesc(String status);
}
