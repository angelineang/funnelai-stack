package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * One recorded GEO (Generative Engine Optimization) check: a staff member asked
 * an AI engine (ChatGPT / Gemini / Perplexity / other) a tracked query and
 * recorded whether this business was mentioned / cited. Manual or CSV-imported
 * only — Antcore never fabricates AI visibility data.
 */
@Entity
@Table(name = "geo_check", indexes = {
        @Index(name = "idx_geo_check_tenant_checked", columnList = "tenant_id,checked_at")
})
@Getter
@Setter
public class GeoCheck {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    /** CHATGPT, GEMINI, PERPLEXITY or OTHER. */
    @Column(nullable = false, length = 32)
    private String engine;

    @Column(nullable = false, length = 512)
    private String query;

    @Column(nullable = false)
    private boolean mentioned = false;

    @Column(nullable = false)
    private boolean cited = false;

    /** Rank/position in the AI answer list when mentioned, null if unknown. */
    @Column(name = "position")
    private Integer position;

    @Column(name = "source_url", length = 2048)
    private String sourceUrl;

    @Type(type = "text")
    @Column(name = "note")
    private String note;

    @Column(name = "checked_at", nullable = false)
    private Instant checkedAt = Instant.now();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
