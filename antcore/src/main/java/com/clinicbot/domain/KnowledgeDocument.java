package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * One uploaded file while it is being read, after it failed, or after its chunks were stored.
 * A finished upload has a null status. Typed knowledge does not get a row here.
 */
@Entity
@Table(name = "knowledge_document", indexes = {
        @Index(name = "idx_kb_doc_tenant", columnList = "tenant_id"),
        @Index(name = "idx_kb_doc_key", columnList = "tenant_id,document_key")
})
@Getter
@Setter
public class KnowledgeDocument {

    public static final String EXTRACTING = "EXTRACTING";
    public static final String FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "document_key", nullable = false, length = 64)
    private String documentKey;

    @Column(length = 255)
    private String title;

    /** Original file name. Same value stored on each chunk as {@code source}. */
    @Column(length = 255)
    private String source;

    @Column(name = "file_name", length = 255)
    private String fileName;

    @Column(name = "file_size")
    private Long fileSize;

    /** Where the original upload is kept. Empty on older rows that were stored before files were kept. */
    @Column(name = "storage_key", length = 512)
    private String storageKey;

    /** {@link #EXTRACTING}, {@link #FAILED}, or null once the chunks are stored. */
    @Column(length = 32)
    private String status;

    @Type(type = "text")
    @Column(name = "error_message")
    private String error;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    // Stage A governance metadata, mirrored from the stored chunks. Nullable
    // for rows written before this change (old-DB safe).
    /** SHA-256 of the extracted document text; identical re-uploads share it. */
    @Column(name = "content_hash", length = 64)
    private String contentHash;

    @Column(name = "version")
    private Integer version;

    @Column(name = "effective_at")
    private Instant effectiveAt;

    @Column(name = "pipeline_version", length = 32)
    private String pipelineVersion;

    @Column(name = "uploaded_by", length = 255)
    private String uploadedBy;

}
