package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * Stored AI-generated owner report (Analytics → AI-Generated Reports).
 * Body is generated only from cached real data (StrategyEvidenceService);
 * a tenant with no data gets an honest no-data report listing the enable
 * steps instead of invented numbers. Portal-only: never emailed/WhatsApped.
 */
@Entity
@Table(name = "ai_report", indexes = {
        @Index(name = "idx_ai_report_tenant_created", columnList = "tenant_id,created_at")
})
@Getter
@Setter
public class AiReport {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 200)
    private String title;

    @Type(type = "text")
    @Column(nullable = false)
    private String body;

    /** Portal language the report was written in: en / ms / zh. */
    @Column(length = 8)
    private String language;

    /** Comma-separated evidence source ids actually used, e.g. seo,social,funnel. */
    @Column(length = 200)
    private String sources;

    /** manual (Generate button) or weekly (Monday 08:00 Asia/Kuala_Lumpur). */
    @Column(name = "generated_by", length = 16)
    private String generatedBy;

    @Column(name = "tokens_used", nullable = false)
    private int tokensUsed;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
