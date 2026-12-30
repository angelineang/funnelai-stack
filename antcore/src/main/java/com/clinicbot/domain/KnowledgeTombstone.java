package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/**
 * Audit record left behind when knowledge is deleted or replaced (Stage B).
 * The chunks themselves are removed, so retrieval can never resurrect them;
 * this row only proves what was removed, when, by whom, and what replaced it.
 * All columns beyond tenant/reason/deleted_at are nullable so a tombstone can
 * be written for legacy rows that predate Stage A metadata.
 */
@Entity
@Table(name = "knowledge_tombstone", indexes = {
        @Index(name = "idx_kb_tomb_tenant", columnList = "tenant_id,deleted_at"),
        @Index(name = "idx_kb_tomb_key", columnList = "tenant_id,document_key")
})
@Getter
@Setter
public class KnowledgeTombstone {

    public static final String DELETED = "DELETED";
    public static final String REPLACED = "REPLACED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "branch_id")
    private Long branchId;

    /** Document key of the removed version; null for loose legacy chunks. */
    @Column(name = "document_key", length = 64)
    private String documentKey;

    /** SHA-256 of the removed document when known (Stage A metadata). */
    @Column(name = "document_hash", length = 64)
    private String documentHash;

    @Column(length = 255)
    private String title;

    @Column(length = 255)
    private String source;

    /** Version of the removed document, when known. */
    @Column(name = "version")
    private Integer version;

    @Column(name = "chunks_removed")
    private Integer chunksRemoved;

    /** {@link #DELETED} or {@link #REPLACED}. */
    @Column(nullable = false, length = 16)
    private String reason;

    /** Who removed it (portal/company identity when known). */
    @Column(length = 255)
    private String actor;

    /** Document key / hash of the version that replaced this one, when replaced. */
    @Column(name = "superseded_by_key", length = 64)
    private String supersededByKey;

    @Column(name = "superseded_by_hash", length = 64)
    private String supersededByHash;

    @Column(name = "deleted_at", nullable = false)
    private Instant deletedAt = Instant.now();
}
