package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * Durable per-customer memory for one tenant. Strictly tenant-scoped:
 * the same phone number at two businesses has two unrelated rows.
 * Facts are stored as {@code key=value} lines (see CustomerMemoryService).
 */
@Entity
@Table(name = "customer_memory", indexes = {
        @Index(name = "idx_customer_memory_tenant_wa", columnList = "tenant_id,wa_user", unique = true)
})
@Getter
@Setter
public class CustomerMemory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "wa_user", nullable = false, length = 64)
    private String waUser;

    /** Shared customer identity across channels. Null on older rows. */
    @Column(name = "customer_id")
    private Long customerId;

    /** Preferred reply language: en, ms, or zh. */
    @Column(length = 8)
    private String language;

    @Type(type = "text")
    @Column(name = "facts")
    private String facts;

    /** Short human-readable summary of the last booking/interaction, if any. */
    @Column(name = "last_booking", length = 255)
    private String lastBooking;

    @Column(name = "interaction_count", nullable = false)
    private int interactionCount = 0;

    /** Nullable for old rows: null/false = memory on, true = customer opted out. */
    @Column(name = "memory_opt_out")
    private Boolean memoryOptOut;

    /** Capped summary lines of past bookings (service + date only, no payment/medical detail). */
    @Type(type = "text")
    @Column(name = "booking_summary")
    private String bookingSummary;

    /** Staff correction note, e.g. "prefers to be called Mei, not May". */
    @Type(type = "text")
    @Column(name = "staff_note")
    private String staffNote;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
