package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "social_post", indexes = {
        @Index(name = "idx_social_post_tenant_created", columnList = "tenant_id,created_at"),
        @Index(name = "idx_social_post_tenant_platform_created", columnList = "tenant_id,platform,created_at")})
@Getter
@Setter
public class SocialPost {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private SocialPlatform platform;

    @Column(nullable = false, length = 8)
    private String locale = "en";

    @Type(type = "text")
    @Column(nullable = false)
    private String caption;

    /** Signed FB/IG CDN URLs exceed 512 chars; truncating breaks the signature. */
    @Column(name = "media_url", length = 2048)
    private String mediaUrl;

    @Column(name = "cta_whatsapp_link", length = 512)
    private String ctaWhatsappLink;

    @Column(name = "utm_campaign", length = 128)
    private String utmCampaign;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SocialPostStatus status = SocialPostStatus.DRAFT;

    @Column(name = "scheduled_at")
    private Instant scheduledAt;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "external_post_id", length = 128)
    private String externalPostId;

    /** Real post permalink fetched from Graph (FB permalink_url / IG permalink). */
    @Column(name = "permalink", length = 2048)
    private String permalink;

    /** antcore (scheduled here) | facebook-feed | instagram-media | instagram-story. */
    @Column(name = "source", length = 32)
    private String source = "antcore";

    /** Graph media type/product type when known (IMAGE, VIDEO, REELS, STORY...). */
    @Column(name = "media_type", length = 32)
    private String mediaType;

    /** Cached per-post/story Meta insights JSON. Null = never synced. */
    @Type(type = "text")
    @Column(name = "insights_json")
    private String insightsJson;

    @Column(name = "insights_synced_at")
    private Instant insightsSyncedAt;

    /** Sanitised per-post insights error/partial note. Never a token. */
    @Type(type = "text")
    @Column(name = "insights_error")
    private String insightsError;

    @Column(name = "comment_count")
    private Integer commentCount;

    /** Real reactions total from Graph (FB reactions summary / IG like_count); null = not fetched yet (old rows). */
    @Column(name = "like_count")
    private Integer likeCount;

    @Column(name = "error_message", length = 512)
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

}
