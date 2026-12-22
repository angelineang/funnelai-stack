package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/**
 * Dedupe ledger for push events. The poller claims an event by inserting its
 * key first, so a handover / new lead / booking is pushed at most once even
 * across restarts and overlapping scans.
 */
@Entity
@Table(name = "push_notification_log", indexes = {
        @Index(name = "idx_push_log_tenant", columnList = "tenant_id,created_at")
})
@Getter
@Setter
public class PushNotificationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    /** handover, new_lead or booking. */
    @Column(nullable = false, length = 32)
    private String type;

    @Column(name = "dedupe_key", nullable = false, unique = true, length = 191)
    private String dedupeKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
