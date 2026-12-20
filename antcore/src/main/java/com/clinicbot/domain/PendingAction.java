package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/**
 * A guarded agent action awaiting the customer's explicit confirmation
 * (e.g. "Reply YES to book Sat 3:00 PM"). Nothing is executed until the
 * customer confirms before {@link #expiresAt}.
 */
@Entity
@Table(name = "pending_action", indexes = {
        @Index(name = "idx_pending_action_tenant_wa", columnList = "tenant_id,wa_user,status")
})
@Getter
@Setter
public class PendingAction {

    public static final String TYPE_BOOKING = "BOOKING";
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_REQUEST_SENT = "REQUEST_SENT";
    public static final String STATUS_CANCELLED = "CANCELLED";
    public static final String STATUS_EXPIRED = "EXPIRED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "wa_user", nullable = false, length = 64)
    private String waUser;

    @Column(nullable = false, length = 32)
    private String type = TYPE_BOOKING;

    @Column(nullable = false, length = 16)
    private String status = STATUS_PENDING;

    @Column(name = "slot_start")
    private Instant slotStart;

    @Column(length = 255)
    private String treatment;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
