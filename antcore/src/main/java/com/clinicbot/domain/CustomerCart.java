package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Index;
import javax.persistence.Table;
import java.time.Instant;

/**
 * One customer's retail cart / product order (P1d). A SERVICE business
 * never gets one: the chat flow refuses before any row is created.
 *
 * Checkout does not charge anything. It parks the cart in
 * PENDING_OWNER_CONFIRM; only an owner/admin confirm creates the existing
 * Stripe payment link (CustomerPayment) for the exact snapshot total.
 * Paid state is read back from that payment row, never assumed here.
 */
@Entity
@Table(name = "customer_cart", indexes = {
        @Index(name = "idx_cart_tenant_status", columnList = "tenant_id,status"),
        @Index(name = "idx_cart_tenant_wa", columnList = "tenant_id,wa_user")
})
@Getter
@Setter
public class CustomerCart {

    public static final String OPEN = "OPEN";
    public static final String PENDING_OWNER_CONFIRM = "PENDING_OWNER_CONFIRM";
    public static final String PAYMENT_LINK_SENT = "PAYMENT_LINK_SENT";
    public static final String ABANDONED = "ABANDONED";
    public static final String CANCELLED = "CANCELLED";

    public static final String DELIVERY = "DELIVERY";
    public static final String PICKUP = "PICKUP";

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

    /** HYBRID add-on: the booking this product order attaches to. Null for plain retail. */
    @Column(name = "booking_id")
    private Long bookingId;

    @Column(nullable = false, length = 32)
    private String status = OPEN;

    /** DELIVERY or PICKUP, chosen at checkout. Null while still shopping. */
    @Column(length = 16)
    private String fulfilment;

    @Column(name = "delivery_address", length = 500)
    private String deliveryAddress;

    /** Snapshot totals in sen, frozen at checkout so later price edits cannot change an order. */
    @Column(name = "subtotal_sen")
    private Long subtotalSen;

    @Column(name = "delivery_fee_sen")
    private Long deliveryFeeSen;

    @Column(name = "total_sen")
    private Long totalSen;

    /** Existing CustomerPayment row created on owner confirm. Null until then. */
    @Column(name = "payment_id")
    private Long paymentId;

    @Column(name = "owner_confirmed_by", length = 128)
    private String ownerConfirmedBy;

    @Column(name = "owner_confirmed_at")
    private Instant ownerConfirmedAt;

    /** When the abandoned-cart recovery hook fired for this cart. */
    @Column(name = "recovery_hook_at")
    private Instant recoveryHookAt;

    @Column(name = "checked_out_at")
    private Instant checkedOutAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    public boolean isOpen() {
        return OPEN.equals(status) || ABANDONED.equals(status);
    }
}
