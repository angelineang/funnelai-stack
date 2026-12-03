package com.clinicbot.domain;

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
public class KnowledgeDocument {

    public static final String EXTRACTING = "EXTRACTING";
    public static final String FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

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

    /** {@link #EXTRACTING}, {@link #FAILED}, or null once the chunks are stored. */
    @Column(length = 32)
    private String status;

    @Type(type = "text")
    @Column(name = "error_message")
    private String error;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getDocumentKey() { return documentKey; }
    public void setDocumentKey(String documentKey) { this.documentKey = documentKey; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public Long getFileSize() { return fileSize; }
    public void setFileSize(Long fileSize) { this.fileSize = fileSize; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
