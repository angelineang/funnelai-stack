package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Index;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * One recovery-automation decision (P1e): a no-show, abandoned-enquiry/cart
 * or review-request message that was sent, stopped, or failed.
 *
 * The unique (tenant, kind, source_key) row is claimed BEFORE sending, so
 * scheduler retries / overlapping runs can never double-send the same
 * trigger. source_key identifies the trigger episode, e.g.
 * "booking:42", "cart:9", "lead:7:1712345678" (lead + last-message epoch,
 * so a fresh silence after a reply is a new episode).
 */
@Entity
@Table(name = "recovery_send",
        uniqueConstraints = @UniqueConstraint(name = "uq_recovery_tenant_kind_source",
                columnNames = {"tenant_id", "kind", "source_key"}),
        indexes = {
                @Index(name = "idx_recovery_tenant_created", columnList = "tenant_id,created_at"),
                @Index(name = "idx_recovery_tenant_kind_sent", columnList = "tenant_id,kind,sent_at")
        })
@Getter
@Setter
public class RecoverySend {

    public static final String KIND_NO_SHOW = "no_show";
    public static final String KIND_ABANDONED = "abandoned";
    public static final String KIND_REVIEW = "review";

    public static final String SENDING = "SENDING";
    public static final String SENT = "SENT";
    public static final String FAILED = "FAILED";
    /** Terminal stops: replied / booked again / opted out / completed / status changed. */
    public static final String STOPPED_PREFIX = "STOPPED_";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    /** no_show, abandoned or review. */
    @Column(nullable = false, length = 32)
    private String kind;

    @Column(name = "source_key", nullable = false, length = 128)
    private String sourceKey;

    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "booking_id")
    private Long bookingId;

    @Column(name = "cart_id")
    private Long cartId;

    @Column(name = "customer_name", length = 128)
    private String customerName;

    @Column(nullable = false, length = 32)
    private String status = SENDING;

    /** TEMPLATE (outside 24h) or FREE_TEXT (inside 24h). Null until sent. */
    @Column(length = 16)
    private String channel;

    @Column(name = "template_name", length = 128)
    private String templateName;

    @Column(name = "trigger_at")
    private Instant triggerAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "attempts")
    private Integer attempts;

    @Type(type = "text")
    @Column(name = "error")
    private String error;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
