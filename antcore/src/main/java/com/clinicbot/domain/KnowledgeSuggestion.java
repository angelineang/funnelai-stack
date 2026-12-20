package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * A reviewable knowledge suggestion learned from a human correction or an
 * unanswered/low-confidence question. Nothing enters the knowledge base
 * until the owner approves it (see CorrectionLearningService).
 */
@Entity
@Table(name = "knowledge_suggestion", indexes = {
        @Index(name = "idx_knowledge_suggestion_tenant_status", columnList = "tenant_id,status"),
        @Index(name = "idx_knowledge_suggestion_tenant_cluster", columnList = "tenant_id,cluster_key")
})
@Getter
@Setter
public class KnowledgeSuggestion {

    public static final String SOURCE_STAFF_REPLY = "STAFF_REPLY";
    public static final String SOURCE_UNANSWERED = "UNANSWERED";
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    /** Normalised question tokens; similar questions share a cluster. */
    @Column(name = "cluster_key", nullable = false, length = 255)
    private String clusterKey;

    @Type(type = "text")
    @Column(nullable = false)
    private String question;

    /** What the bot said before the human stepped in (may be empty). */
    @Type(type = "text")
    @Column(name = "bot_answer")
    private String botAnswer;

    /** The human's answer, proposed as knowledge. Empty for unanswered clusters. */
    @Type(type = "text")
    @Column(name = "suggested_answer")
    private String suggestedAnswer;

    @Column(nullable = false, length = 32)
    private String source = SOURCE_STAFF_REPLY;

    @Column(nullable = false, length = 16)
    private String status = STATUS_PENDING;

    @Column(name = "hit_count", nullable = false)
    private int hitCount = 1;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
