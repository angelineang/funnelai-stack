package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/**
 * Append-only team-inbox audit: assign / reassign / unassign and the first
 * human response of each handover episode (feeds the per-staff SLA report).
 */
@Entity
@Table(name = "inbox_assignment_audit", indexes = {
        @Index(name = "idx_inbox_audit_tenant_wa", columnList = "tenant_id,wa_user"),
        @Index(name = "idx_inbox_audit_tenant_created", columnList = "tenant_id,created_at")
})
@Getter
@Setter
public class InboxAssignmentAudit {
    public static final String ASSIGN = "ASSIGN";
    public static final String REASSIGN = "REASSIGN";
    public static final String UNASSIGN = "UNASSIGN";
    public static final String FIRST_RESPONSE = "FIRST_RESPONSE";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "lead_id")
    private Long leadId;
    @Column(name = "wa_user", length = 191)
    private String waUser;
    @Column(nullable = false, length = 32)
    private String action;
    @Column(name = "from_user_id")
    private Long fromUserId;
    @Column(name = "from_user_name", length = 128)
    private String fromUserName;
    @Column(name = "to_user_id")
    private Long toUserId;
    @Column(name = "to_user_name", length = 128)
    private String toUserName;
    @Column(name = "actor_user_id")
    private Long actorUserId;
    @Column(name = "actor_name", length = 128)
    private String actorName;
    /** FIRST_RESPONSE only: seconds from handover start to the reply. Null when no SLA clock ran. */
    @Column(name = "response_seconds")
    private Long responseSeconds;
    @Column(name = "sla_target_minutes")
    private Integer slaTargetMinutes;
    /** FIRST_RESPONSE only. Null when no SLA clock ran. */
    @Column(name = "sla_breached")
    private Boolean slaBreached;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
