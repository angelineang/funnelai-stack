package com.clinicbot.domain;

import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * QA cache row. {@code embedding_json} stays mapped. The pgvector {@code embedding}
 * vector(1536) column is created by pgvector-hnsw.sql, left unmapped, and written
 * by PgVectorSql when the vector is 1536-d. Cache hits stay pure cosine.
 */
@Entity
@Table(name = "qa_cache", indexes = {
        @Index(name = "idx_qa_tenant", columnList = "tenant_id")
})
public class QaCacheEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Type(type = "text")
    @Column(nullable = false)
    private String question;

    @Type(type = "text")
    @Column(nullable = false)
    private String answer;

    @Type(type = "text")
    @Column(name = "embedding_json")
    private String embeddingJson;

    @Column(name = "hit_count", nullable = false)
    private int hitCount = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "expires_at")
    private Instant expiresAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }
    public String getEmbeddingJson() { return embeddingJson; }
    public void setEmbeddingJson(String embeddingJson) { this.embeddingJson = embeddingJson; }
    public int getHitCount() { return hitCount; }
    public void setHitCount(int hitCount) { this.hitCount = hitCount; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
}
