package com.clinicbot.service;

import java.time.Instant;

/**
 * Governance metadata stored beside one knowledge chunk: which document
 * version it came from, where in the document it sat, and when that version
 * took effect. Every field is nullable on old rows written before Stage A;
 * new ingests populate all of them.
 */
public class KnowledgeChunkMeta {

    /** Bump when chunking/metadata rules change so old rows stay identifiable. */
    public static final String PIPELINE_VERSION = "heading-v1";

    private String contentHash;
    private String documentHash;
    private Integer version;
    private Instant effectiveAt;
    private String sectionPath;
    private Integer chunkIndex;
    private String pipelineVersion = PIPELINE_VERSION;
    private String uploadedBy;

    public String getContentHash() { return contentHash; }
    public void setContentHash(String contentHash) { this.contentHash = contentHash; }
    public String getDocumentHash() { return documentHash; }
    public void setDocumentHash(String documentHash) { this.documentHash = documentHash; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public Instant getEffectiveAt() { return effectiveAt; }
    public void setEffectiveAt(Instant effectiveAt) { this.effectiveAt = effectiveAt; }
    public String getSectionPath() { return sectionPath; }
    public void setSectionPath(String sectionPath) { this.sectionPath = sectionPath; }
    public Integer getChunkIndex() { return chunkIndex; }
    public void setChunkIndex(Integer chunkIndex) { this.chunkIndex = chunkIndex; }
    public String getPipelineVersion() { return pipelineVersion; }
    public void setPipelineVersion(String pipelineVersion) { this.pipelineVersion = pipelineVersion; }
    public String getUploadedBy() { return uploadedBy; }
    public void setUploadedBy(String uploadedBy) { this.uploadedBy = uploadedBy; }
}
