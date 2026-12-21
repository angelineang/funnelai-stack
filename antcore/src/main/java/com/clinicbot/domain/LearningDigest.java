package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/** Daily 09:00 Asia/Kuala_Lumpur snapshot of a tenant's learning queue. */
@Entity
@Table(name = "learning_digest", uniqueConstraints = {
        @UniqueConstraint(name = "uq_learning_digest_tenant_date", columnNames = {"tenant_id", "digest_date"})
}, indexes = {
        @Index(name = "idx_learning_digest_tenant_date", columnList = "tenant_id,digest_date")
})
@Getter
@Setter
public class LearningDigest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    /** ISO date in Asia/Kuala_Lumpur, e.g. 2026-12-22. */
    @Column(name = "digest_date", nullable = false, length = 10)
    private String digestDate;

    @Column(name = "pending_count", nullable = false)
    private int pendingCount;

    @Column(name = "unanswered_count", nullable = false)
    private int unansweredCount;

    @Column(name = "corrections_count", nullable = false)
    private int correctionsCount;

    @Column(name = "oldest_pending_at")
    private Instant oldestPendingAt;

    /** Newline-separated top questions, PII-masked at snapshot time. */
    @Type(type = "text")
    @Column(name = "top_questions")
    private String topQuestions;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
