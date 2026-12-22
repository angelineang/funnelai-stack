package com.clinicbot.repository;
import com.clinicbot.domain.StatusCheckRecord;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StatusCheckRecordRepository extends JpaRepository<StatusCheckRecord, Long> {
    java.util.List<StatusCheckRecord> findByComponentAndCheckedAtGreaterThanEqualOrderByCheckedAtAsc(String component, java.time.Instant from);
    long countByComponentAndCheckedAtGreaterThanEqual(String component, java.time.Instant from);
    long countByComponentAndUpTrueAndCheckedAtGreaterThanEqual(String component, java.time.Instant from);
}
