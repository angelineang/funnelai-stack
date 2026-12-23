package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/**
 * One customer payment the team approved: a deposit or full payment for a
 * booking, promo, campaign, or a general charge. The amount is fixed by staff
 * at creation (approvedAmountSen) and the bot may only ever send the link for
 * that exact amount. Card data is never stored here — Stripe Checkout hosts
 * the payment page; we keep only ids, status, method type, invoice/receipt
 * links. Amounts are in sen (MYR minor unit).
 */
@Entity
@Table(name = "customer_payment", indexes = {
        @Index(name = "idx_cpay_tenant_created", columnList = "tenant_id,created_at"),
        @Index(name = "idx_cpay_tenant_lead", columnList = "tenant_id,lead_id"),
        @Index(name = "idx_cpay_tenant_wa", columnList = "tenant_id,wa_user"),
        @Index(name = "idx_cpay_session", columnList = "stripe_session_id")
})
@Getter
@Setter
public class CustomerPayment {

    public static final String PENDING = "PENDING";       // link created, unpaid
    public static final String PAID = "PAID";
    public static final String FAILED = "FAILED";
    public static final String EXPIRED = "EXPIRED";
    public static final String CANCELLED = "CANCELLED";   // staff cancelled the link
    public static final String REFUNDED = "REFUNDED";
    public static final String PARTIALLY_REFUNDED = "PARTIALLY_REFUNDED";
    /** Paid deposit kept after a no-show / late cancel, per deposit policy. */
    public static final String FORFEITED = "FORFEITED";
    public static final String APPLIED = "APPLIED";

    public static final String DEPOSIT = "DEPOSIT";
    public static final String FULL = "FULL";

    public static final String PURPOSE_BOOKING = "BOOKING";
    public static final String PURPOSE_PROMO = "PROMO";
    public static final String PURPOSE_CAMPAIGN = "CAMPAIGN";
    public static final String PURPOSE_GENERAL = "GENERAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "lead_id")
    private Long leadId;

    /** Channel user id of the customer (WhatsApp number / Messenger PSID). */
    @Column(name = "wa_user", length = 64)
    private String waUser;

    @Column(name = "customer_name", length = 128)
    private String customerName;

    @Column(name = "booking_id")
    private Long bookingId;

    @Column(name = "promotion_id")
    private Long promotionId;

    @Column(name = "campaign_id")
    private Long campaignId;

    /** DEPOSIT or FULL. */
    @Column(nullable = false, length = 16)
    private String kind = FULL;

    /** BOOKING, PROMO, CAMPAIGN or GENERAL. */
    @Column(nullable = false, length = 16)
    private String purpose = PURPOSE_GENERAL;

    @Column(nullable = false, length = 255)
    private String title;

    /** Amount charged, in sen. */
    @Column(name = "amount_sen", nullable = false)
    private long amountSen;

    /**
     * The amount staff approved. The bot sends a link only while
     * amountSen == approvedAmountSen and approvedBy is set.
     */
    @Column(name = "approved_amount_sen", nullable = false)
    private long approvedAmountSen;

    @Column(name = "approved_by", length = 128)
    private String approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    /** Total price when this is a deposit (sen). Null for full payment. */
    @Column(name = "total_sen")
    private Long totalSen;

    @Column(nullable = false, length = 8)
    private String currency = "MYR";

    @Column(nullable = false, length = 24)
    private String status = PENDING;

    /** True only for explicit APP_MOCK_PAYMENT demo links. Never real money. */
    @Column(nullable = false, columnDefinition = "boolean not null default false")
    private boolean mock;

    @Column(name = "checkout_url", length = 1024)
    private String checkoutUrl;

    @Column(name = "stripe_session_id", length = 128)
    private String stripeSessionId;

    @Column(name = "stripe_payment_intent_id", length = 128)
    private String stripePaymentIntentId;

    @Column(name = "stripe_invoice_id", length = 128)
    private String stripeInvoiceId;

    @Column(name = "invoice_url", length = 1024)
    private String invoiceUrl;

    @Column(name = "invoice_pdf_url", length = 1024)
    private String invoicePdfUrl;

    @Column(name = "receipt_url", length = 1024)
    private String receiptUrl;

    /** card, fpx, grabpay... Method type only — never card numbers. */
    @Column(name = "payment_method_type", length = 32)
    private String paymentMethodType;

    /** Payment methods offered on this link, comma-separated. */
    @Column(name = "methods_offered", length = 128)
    private String methodsOffered;

    /** Set when Stripe rejected a method (e.g. FPX not enabled) and we fell back. */
    @Column(name = "method_fallback_note", length = 500)
    private String methodFallbackNote;

    @Column(name = "refunded_sen", nullable = false)
    private long refundedSen;

    @Column(name = "stripe_refund_id", length = 128)
    private String stripeRefundId;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    /** Bot may send this link only for the exact team-approved amount while unpaid. */
    public boolean botMaySend() {
        return PENDING.equals(status)
                && approvedBy != null && !approvedBy.trim().isEmpty()
                && approvedAmountSen == amountSen && amountSen > 0
                && checkoutUrl != null && !checkoutUrl.trim().isEmpty()
                && (expiresAt == null || expiresAt.isAfter(Instant.now()));
    }

    /** Net revenue kept, in sen. Zero until paid. */
    public long netSen() {
        if (PAID.equals(status) || PARTIALLY_REFUNDED.equals(status) || REFUNDED.equals(status)
                || FORFEITED.equals(status)) {
            return Math.max(0L, amountSen - refundedSen);
        }
        return 0L;
    }
}
