package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/**
 * Money ledger row per job. Tenant payments go through the platform Stripe
 * account (PaymentProperties, same account as subscriptions) — never the
 * tenant's own customer-payment Stripe, and never card data on this server.
 * Payouts are recorded by admin after an outside bank transfer (phase 1).
 */
@Entity
@Table(name = "marketplace_payment", indexes = {
        @Index(name = "idx_mkt_pay_job", columnList = "job_id,created_at"),
        @Index(name = "idx_mkt_pay_expert", columnList = "expert_id,created_at")
})
@Getter
@Setter
public class MarketplacePayment {

    public static final String DEPOSIT = "DEPOSIT";
    public static final String BALANCE = "BALANCE";
    public static final String REFUND = "REFUND";
    public static final String PAYOUT = "PAYOUT";

    public static final String PENDING = "PENDING";
    public static final String PAID = "PAID";
    public static final String FAILED = "FAILED";
    public static final String REFUNDED = "REFUNDED";
    public static final String RECORDED = "RECORDED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Column(name = "tenant_id")
    private Long tenantId;

    @Column(name = "expert_id")
    private Long expertId;

    @Column(nullable = false, length = 16)
    private String kind;

    @Column(name = "amount_sen", nullable = false)
    private long amountSen;

    @Column(name = "commission_sen")
    private Long commissionSen;

    @Column(name = "expert_net_sen")
    private Long expertNetSen;

    @Column(nullable = false, length = 16)
    private String status = PENDING;

    /** STRIPE, MOCK (labelled, only when mock payments are on) or MANUAL. */
    @Column(length = 16)
    private String provider;

    @Column(name = "stripe_session_id", length = 128)
    private String stripeSessionId;

    @Column(name = "stripe_payment_intent_id", length = 128)
    private String stripePaymentIntentId;

    @Column(name = "external_ref", length = 128)
    private String externalRef;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "paid_at")
    private Instant paidAt;
}
