package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/**
 * Append-only WhatsApp opt-in / opt-out history. Lead.waOptIn holds the
 * current state; this table proves when each change happened and where it
 * came from (keyword STOP/START, chat consent, staff, bulk-staff, import).
 * New table only — old databases gain it empty, nothing is backfilled or
 * assumed, so a contact with no record is still "never recorded".
 */
@Entity
@Table(name = "wa_opt_in_record", indexes = {
        @Index(name = "idx_wa_optin_tenant_lead", columnList = "tenant_id,lead_id,created_at"),
        @Index(name = "idx_wa_optin_tenant_wa", columnList = "tenant_id,wa_user,created_at")})
@Getter
@Setter
public class WaOptInRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    /** Null when a STOP/START arrived before any lead row existed. */
    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "wa_user", length = 191)
    private String waUser;

    @Column(name = "opt_in", nullable = false)
    private boolean optIn;

    /** keyword, chat, staff, bulk-staff, import. */
    @Column(length = 32)
    private String source;

    /** Portal actor label for staff changes; null for customer keywords. */
    @Column(length = 191)
    private String actor;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
