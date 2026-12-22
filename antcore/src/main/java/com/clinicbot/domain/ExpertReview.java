package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/** One review per confirmed paid job. Admin may hide abuse, never edit rating. */
@Entity
@Table(name = "expert_review", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"job_id"})
}, indexes = {
        @Index(name = "idx_expert_review_expert", columnList = "expert_id,created_at")
})
@Getter
@Setter
public class ExpertReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "expert_id", nullable = false)
    private Long expertId;

    @Column(nullable = false)
    private int rating;

    @Type(type = "text")
    @Column
    private String text;

    @Column(nullable = false)
    private boolean visible = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
