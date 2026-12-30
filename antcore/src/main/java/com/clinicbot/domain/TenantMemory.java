package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * Muse-style curated long-term memory for one tenant (business).
 *
 * <p>One row is one distilled fact/preference/policy, grouped by category
 * (topic file). It is never a raw chat dump. Editing creates a new version
 * row and marks the old row {@link #STATUS_SUPERSEDED}; superseded/deleted
 * rows are retained for history/audit and are excluded from retrieval.
 * Strictly tenant-scoped: every query pre-filters by tenant_id.
 */
@Entity
@Table(name = "tenant_memory", indexes = {
        @Index(name = "idx_tenant_memory_tenant_status", columnList = "tenant_id,status"),
        @Index(name = "idx_tenant_memory_tenant_topic", columnList = "tenant_id,topic_key,status"),
        @Index(name = "idx_tenant_memory_tenant_category", columnList = "tenant_id,category,status")
})
@Getter
@Setter
public class TenantMemory {

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_SUPERSEDED = "SUPERSEDED";
    public static final String STATUS_DELETED = "DELETED";

    public static final String SOURCE_MANUAL = "MANUAL";
    public static final String SOURCE_CORRECTION = "CORRECTION";
    public static final String SOURCE_KNOWLEDGE = "KNOWLEDGE";
    public static final String SOURCE_UNANSWERED = "UNANSWERED";

    public static final String CAT_POLICIES = "POLICIES";
    public static final String CAT_PRICING = "PRICING";
    public static final String CAT_SERVICES = "SERVICES";
    public static final String CAT_TONE = "TONE";
    public static final String CAT_OPERATIONS = "OPERATIONS";
    public static final String CAT_GENERAL = "GENERAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    /** Topic-file category: POLICIES/PRICING/SERVICES/TONE/OPERATIONS/GENERAL. */
    @Column(nullable = false, length = 32)
    private String category = CAT_GENERAL;

    @Column(nullable = false, length = 191)
    private String title;

    /** Normalised category+title; versions of one fact share a topic key. */
    @Column(name = "topic_key", nullable = false, length = 255)
    private String topicKey;

    @Type(type = "text")
    @Column(nullable = false)
    private String content;

    /** MANUAL / CORRECTION / KNOWLEDGE / UNANSWERED. */
    @Column(nullable = false, length = 32)
    private String source = SOURCE_MANUAL;

    /** Optional provenance reference, e.g. knowledge suggestion id. */
    @Column(name = "source_ref", length = 64)
    private String sourceRef;

    @Column(nullable = false, length = 16)
    private String status = STATUS_ACTIVE;

    @Column(name = "version_no", nullable = false)
    private int versionNo = 1;

    /** Previous version row this row replaced, if any. */
    @Column(name = "supersedes_id")
    private Long supersedesId;

    /** Newer version row that replaced this row, if any. */
    @Column(name = "superseded_by_id")
    private Long supersededById;

    @Column(name = "superseded_at")
    private Instant supersededAt;

    /** When this fact takes effect; null = effective immediately. */
    @Column(name = "effective_at")
    private Instant effectiveAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
