package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import javax.persistence.*;
import java.time.Instant;

/** Audit + undo record for one customer merge. Snapshot lines let Unmerge
 *  restore leads, stamp cards and memory exactly as they were. */
@Entity
@Table(name = "customer_merge_audit", indexes = {
        @Index(name = "idx_customer_merge_audit_tenant", columnList = "tenant_id,target_customer_id")
})
@Getter
@Setter
public class CustomerMergeAudit {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "source_customer_id")
    private Long sourceCustomerId;
    @Column(name = "target_customer_id", nullable = false)
    private Long targetCustomerId;
    /** auto-strong or manual. */
    @Column(length = 16)
    private String kind;
    @Column(length = 255)
    private String reason;
    /** Comma-separated lead ids moved from source to target. */
    @Column(name = "moved_lead_ids", length = 1000)
    private String movedLeadIds;
    /** Lines: cardId|waUser|programId|yearMonth|stamps|status before merge. */
    @Column(name = "stamp_snapshot", columnDefinition = "text")
    private String stampSnapshot;
    /** Lines: leadId|loyaltyStamps before merge. */
    @Column(name = "lead_stamp_snapshot", length = 1000)
    private String leadStampSnapshot;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @Column(name = "undone_at")
    private Instant undoneAt;
}
