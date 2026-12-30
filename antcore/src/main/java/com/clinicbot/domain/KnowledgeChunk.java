package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * Knowledge row. {@code embedding_json} stays the Hibernate-mapped copy.
 * {@code embedding vector(1536)} is created by pgvector-hnsw.sql for the HNSW index
 * and is not a field: Hibernate 5 cannot map pgvector. A 1536-d write also goes
 * through PgVectorSql. Shorter vectors stay JSON only.
 */
@Entity
@Table(name = "knowledge_chunk", indexes = {
        @Index(name = "idx_kb_tenant", columnList = "tenant_id"),
        @Index(name = "idx_kb_document", columnList = "tenant_id,document_key"),
        @Index(name = "idx_kb_content_hash", columnList = "tenant_id,content_hash"),
        @Index(name = "idx_kb_document_hash", columnList = "tenant_id,document_hash")
})
@Getter
@Setter
public class KnowledgeChunk {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;

    @Column(length = 255)
    private String title;

    @Type(type = "text")
    @Column(nullable = false)
    private String content;

    @Type(type = "text")
    @Column(name = "embedding_json")
    private String embeddingJson;

    @Column(length = 255)
    private String source;

    /** Shared by every chunk written from one save or one uploaded file. */
    @Column(name = "document_key", length = 64)
    private String documentKey;

    /** Title typed by the user, or the file name. Chunk {@link #title} may still carry a part suffix. */
    @Column(name = "document_title", length = 255)
    private String documentTitle;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    // Stage A governance metadata. All nullable so rows stored before this
    // change keep working; Hibernate ddl-auto=update adds the columns on the
    // old database without touching existing rows.
    /** SHA-256 of this chunk's normalized text. */
    @Column(name = "content_hash", length = 64)
    private String contentHash;

    /** SHA-256 of the whole source document; identical re-uploads share it. */
    @Column(name = "document_hash", length = 64)
    private String documentHash;

    /** Document version within its source+title identity, starting at 1. */
    @Column(name = "version")
    private Integer version;

    /** When this version took effect (ingest time for Stage A). */
    @Column(name = "effective_at")
    private Instant effectiveAt;

    /** Heading path inside the document, e.g. "Facial > Trial". */
    @Column(name = "section_path", length = 512)
    private String sectionPath;

    /** 0-based position of this chunk inside its document. */
    @Column(name = "chunk_index")
    private Integer chunkIndex;

    /** Chunking/metadata pipeline that wrote the row, e.g. "heading-v1". */
    @Column(name = "pipeline_version", length = 32)
    private String pipelineVersion;

    /** Who uploaded it (portal user when known, otherwise the company code). */
    @Column(name = "uploaded_by", length = 255)
    private String uploadedBy;

    // Stage B conflict handling. Nullable: null means this chunk is current.
    // Set when a newer same-topic chunk states a different fact (hours,
    // policy, date, number, price); retrieval excludes superseded chunks so
    // the bot uses the newest value instead of silently merging both.
    @Column(name = "superseded_at")
    private Instant supersededAt;

    /** Document key of the newer version that superseded this chunk. */
    @Column(name = "superseded_by", length = 64)
    private String supersededBy;

}
