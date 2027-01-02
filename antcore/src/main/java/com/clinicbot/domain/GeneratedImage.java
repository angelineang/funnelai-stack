package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * One Runware-generated image for a company (Social / ads Phase 1).
 * Starts PENDING: the owner must Approve before it can be attached to a
 * post or ad; Discard keeps the row as history. Approved images are
 * copied into tenant storage and served by an unguessable public token
 * so Meta can fetch them. Never fabricated: rows exist only after a
 * real provider response.
 */
@Entity
@Table(name = "generated_image", indexes = {
        @Index(name = "idx_generated_image_tenant_created", columnList = "tenant_id,created_at")
})
@Getter
@Setter
public class GeneratedImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    /** SOCIAL or ADS. */
    @Column(nullable = false, length = 16)
    private String surface;

    /** generate, removeBackground or upscale. */
    @Column(nullable = false, length = 32)
    private String operation;

    @Type(type = "text")
    @Column(name = "prompt")
    private String prompt;

    @Column(length = 128)
    private String model;

    private Integer width;
    private Integer height;

    /** Provider preview URL (before approval). */
    @Column(name = "provider_url", length = 2048)
    private String providerUrl;

    /** Tenant storage key after approval copy. */
    @Column(name = "storage_key", length = 512)
    private String storageKey;

    /** Unguessable token for the public approved-image URL. */
    @Column(name = "public_token", length = 64, unique = true)
    private String publicToken;

    /** PENDING, APPROVED or DISCARDED. */
    @Column(nullable = false, length = 16)
    private String status = "PENDING";

    /** Estimated provider cost (RM) metered for this generation. */
    @Column(name = "cost_rm")
    private Double costRm;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "decided_at")
    private Instant decidedAt;
}
