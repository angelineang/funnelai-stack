package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * One recorded GEO (Generative Engine Optimization) check: an AI engine
 * (ChatGPT / Gemini / Perplexity / other) was asked a tracked query and the
 * business mention / citation was recorded. Manual, CSV-imported, or AUTO
 * (Antcore queried the engine API itself; model + excerpt kept as evidence).
 * Antcore never fabricates AI visibility data.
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

    /** MANUAL, CSV or AUTO. Null on rows recorded before auto checks = manual. */
    @Column(name = "source", length = 16)
    private String source;

    /** API model that answered an AUTO check (e.g. gpt-4o-mini, sonar). */
    @Column(name = "model", length = 128)
    private String model;

    /** Truncated answer excerpt for AUTO checks, so the result is auditable. */
    @Type(type = "text")
    @Column(name = "excerpt")
    private String excerpt;

    /** Tokens the engine reported for an AUTO check, when available. */
    @Column(name = "tokens")
    private Integer tokens;

    @Column(name = "checked_at", nullable = false)
    private Instant checkedAt = Instant.now();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
