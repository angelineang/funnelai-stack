package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * Auto-drafted memory proposal. Staff never write memory from scratch as the
 * main path: proposals are extracted deterministically from business setup,
 * knowledge documents, staff corrections and customer chats/bookings, and
 * staff only approve / edit / reject. Nothing here is trusted by the bot
 * until approved into TenantMemory / CustomerMemory.
 */
@Entity
@Table(name = "memory_proposal", indexes = {
        @Index(name = "idx_memory_proposal_tenant_status", columnList = "tenant_id,scope,status"),
        @Index(name = "idx_memory_proposal_tenant_dedupe", columnList = "tenant_id,dedupe_key", unique = true),
        @Index(name = "idx_memory_proposal_tenant_wa", columnList = "tenant_id,wa_user,status")
})
@Getter
@Setter
public class MemoryProposal {

    public static final String SCOPE_TENANT = "TENANT";
    public static final String SCOPE_CUSTOMER = "CUSTOMER";
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";

    public static final String SOURCE_SETUP = "SETUP";
    public static final String SOURCE_KNOWLEDGE = "KNOWLEDGE";
    public static final String SOURCE_CORRECTION = "CORRECTION";
    public static final String SOURCE_CUSTOMER_CHAT = "CUSTOMER_CHAT";
    public static final String SOURCE_BOOKING = "BOOKING";
    public static final String SOURCE_LEAD = "LEAD";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 16)
    private String scope = SCOPE_TENANT;

    /** Customer scope only: channel identity the proposal belongs to. */
    @Column(name = "wa_user", length = 64)
    private String waUser;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(nullable = false, length = 32)
    private String category = TenantMemory.CAT_GENERAL;

    @Column(nullable = false, length = 191)
    private String title;

    @Type(type = "text")
    @Column(nullable = false)
    private String content;

    @Column(nullable = false, length = 32)
    private String source = SOURCE_KNOWLEDGE;

    /** Provenance, e.g. chunk:123, doc:abc, setup:businessAddress, chat:456. */
    @Column(name = "source_ref", length = 255)
    private String sourceRef;

    /** Tenant-unique dedupe hash so re-seeding never duplicates a proposal. */
    @Column(name = "dedupe_key", nullable = false, length = 128)
    private String dedupeKey;

    @Column(nullable = false, length = 16)
    private String status = STATUS_PENDING;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
