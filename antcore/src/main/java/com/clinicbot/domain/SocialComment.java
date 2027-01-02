package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/** One Facebook (or IG) Page comment pulled from Graph for a company. */
@Entity
@Table(name = "social_comment", indexes = {
        @Index(name = "idx_social_comment_tenant_created", columnList = "tenant_id,created_at"),
        @Index(name = "idx_social_comment_status", columnList = "tenant_id,reply_status"),
        @Index(name = "idx_social_comment_tenant_commented", columnList = "tenant_id,commented_at"),
        @Index(name = "idx_social_comment_tenant_platform_status", columnList = "tenant_id,platform,reply_status,commented_at")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_social_comment_external", columnNames = "external_comment_id")
})
@Getter
@Setter
public class SocialComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private SocialPlatform platform = SocialPlatform.FACEBOOK;

    @Column(name = "external_post_id", length = 128)
    private String externalPostId;

    @Column(name = "external_comment_id", nullable = false, length = 128)
    private String externalCommentId;

    @Column(name = "author_id", length = 128)
    private String authorId;

    @Column(name = "author_name", length = 255)
    private String authorName;

    /** Commenter profile picture (Graph from.picture.data.url), full signed URL. */
    @Column(name = "author_avatar_url", length = 2048)
    private String authorAvatarUrl;

    @Type(type = "text")
    @Column(name = "message")
    private String message;

    /** Sticker/photo attachment image (Graph attachment.media.image.src), full signed URL. */
    @Column(name = "attachment_url", length = 2048)
    private String attachmentUrl;

    @Column(name = "attachment_type", length = 64)
    private String attachmentType;

    /** True when the comment came from the Page itself (do not auto-reply). */
    @Column(name = "from_page", nullable = false)
    private boolean fromPage = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "reply_status", nullable = false, length = 16)
    private SocialCommentStatus replyStatus = SocialCommentStatus.PENDING;

    @Type(type = "text")
    @Column(name = "reply_text")
    private String replyText;

    @Column(name = "reply_external_id", length = 128)
    private String replyExternalId;

    @Column(name = "replied_at")
    private Instant repliedAt;

    @Column(name = "error_message", length = 512)
    private String errorMessage;

    @Column(name = "commented_at")
    private Instant commentedAt;

    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt = Instant.now();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
