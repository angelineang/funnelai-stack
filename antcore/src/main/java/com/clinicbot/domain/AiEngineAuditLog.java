package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.Instant;

/** Audit trail for AI Engine mode/key changes. Never contains key material. */
@Entity
@Table(name = "ai_engine_audit_log")
@Getter
@Setter
public class AiEngineAuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    /** Portal user email/username, or "system" for startup migration. */
    @Column(length = 160)
    private String actor;

    /** MODE_SWITCH, KEY_SAVE, KEY_REMOVE, KEY_TEST, ROUTING_PREF, MIGRATION. */
    @Column(nullable = false, length = 32)
    private String action;

    @Column(length = 32)
    private String provider;

    /** PLATFORM (Smart Routing) or BYOK, when relevant. */
    @Column(length = 16)
    private String mode;

    @Column(length = 255)
    private String detail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
