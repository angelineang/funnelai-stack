package com.clinicbot.repository;

import com.clinicbot.domain.PushNotificationLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PushNotificationLogRepository extends JpaRepository<PushNotificationLog, Long> {
    boolean existsByDedupeKey(String dedupeKey);
}
