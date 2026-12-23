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
        @Index(name = "idx_kb_document", columnList = "tenant_id,document_key")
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

}
