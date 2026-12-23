package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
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
@Getter
@Setter
public class QaCacheEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;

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

    /**
     * Fingerprint of tenant knowledge+promotions when this answer was cached.
     * A hit is only served while the fingerprint still matches, so price/promo
     * or knowledge edits never serve a stale cached answer. Null on old rows
     * (treated as stale).
     */
    @Column(name = "knowledge_version", length = 96)
    private String knowledgeVersion;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "expires_at")
    private Instant expiresAt;

}
