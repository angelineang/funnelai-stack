package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * One tenant hiring one approved expert.
 * Pipeline: REQUESTED -> QUOTED -> ACCEPTED (awaiting deposit)
 *   -> IN_PROGRESS (deposit paid) -> DELIVERED -> CONFIRMED
 *   (+ payoutStatus DUE -> PAID), or DECLINED / CANCELLED / DISPUTED.
 * Money in sen (MYR). Commission and deposit percent are snapshotted when
 * the tenant accepts the quote, so later config changes never rewrite a job.
 */
@Entity
@Table(name = "marketplace_job", indexes = {
        @Index(name = "idx_mkt_job_tenant", columnList = "tenant_id,created_at"),
        @Index(name = "idx_mkt_job_expert", columnList = "expert_id,created_at"),
        @Index(name = "idx_mkt_job_status", columnList = "status,created_at")
})
@Getter
@Setter
public class MarketplaceJob {

    public static final String REQUESTED = "REQUESTED";
    public static final String QUOTED = "QUOTED";
    public static final String ACCEPTED = "ACCEPTED";
    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String DELIVERED = "DELIVERED";
    public static final String CONFIRMED = "CONFIRMED";
    public static final String DECLINED = "DECLINED";
    public static final String CANCELLED = "CANCELLED";
    public static final String DISPUTED = "DISPUTED";

    public static final String PAYOUT_NOT_DUE = "NOT_DUE";
    public static final String PAYOUT_DUE = "DUE";
    public static final String PAYOUT_PAID = "PAID";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "tenant_code", length = 64)
    private String tenantCode;

    @Column(name = "expert_id", nullable = false)
    private Long expertId;

    @Column(nullable = false, length = 200)
    private String title;

    @Type(type = "text")
    @Column(nullable = false)
    private String brief;

    @Column(name = "budget_sen")
    private Long budgetSen;

    /** Free-form deadline date (yyyy-MM-dd) chosen by the tenant. */
    @Column(length = 32)
    private String deadline;

    @Column(nullable = false, length = 16)
    private String status = REQUESTED;

    @Column(name = "quote_sen")
    private Long quoteSen;

    @Type(type = "text")
    @Column(name = "quote_note")
    private String quoteNote;

    @Column(name = "quoted_at")
    private Instant quotedAt;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    /** Snapshotted at quote acceptance. */
    @Column(name = "commission_percent")
    private Integer commissionPercent;

    @Column(name = "deposit_percent")
    private Integer depositPercent;

    @Column(name = "deposit_sen")
    private Long depositSen;

    @Column(name = "balance_sen")
    private Long balanceSen;

    @Column(name = "commission_sen")
    private Long commissionSen;

    @Column(name = "expert_net_sen")
    private Long expertNetSen;

    @Column(name = "deposit_paid_at")
    private Instant depositPaidAt;

    @Column(name = "balance_paid_at")
    private Instant balancePaidAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "payout_status", nullable = false, length = 16)
    private String payoutStatus = PAYOUT_NOT_DUE;

    @Column(name = "payout_ref", length = 128)
    private String payoutRef;

    @Column(name = "payout_at")
    private Instant payoutAt;

    @Column(name = "contact_revealed_at")
    private Instant contactRevealedAt;

    @Type(type = "text")
    @Column(name = "cancel_reason")
    private String cancelReason;

    @Type(type = "text")
    @Column(name = "dispute_reason")
    private String disputeReason;

    @Type(type = "text")
    @Column(name = "dispute_decision")
    private String disputeDecision;

    @Column(name = "created_by", length = 160)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
