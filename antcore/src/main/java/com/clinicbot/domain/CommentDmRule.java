package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * One Comment-to-DM automation rule: when a Facebook/Instagram comment
 * matches the keyword, post the public reply template (optional) and send
 * the commenter a private DM (Meta private reply) with the message/link.
 */
@Entity
@Table(name = "comment_dm_rule", indexes = {
        @Index(name = "idx_comment_dm_rule_tenant", columnList = "tenant_id,enabled")
})
@Getter
@Setter
public class CommentDmRule {

    public static final String CHANNEL_FACEBOOK = "FACEBOOK";
    public static final String CHANNEL_INSTAGRAM = "INSTAGRAM";
    public static final String CHANNEL_BOTH = "BOTH";

    public static final String MATCH_CONTAINS = "CONTAINS";
    public static final String MATCH_EXACT = "EXACT";

    public static final String SCOPE_ALL = "ALL";
    public static final String SCOPE_SPECIFIC = "SPECIFIC";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 255)
    private String name;

    /** FACEBOOK, INSTAGRAM or BOTH. */
    @Column(nullable = false, length = 16)
    private String channel = CHANNEL_BOTH;

    @Column(nullable = false, length = 128)
    private String keyword;

    /** CONTAINS (substring, case-insensitive) or EXACT (whole comment). */
    @Column(name = "match_type", nullable = false, length = 16)
    private String matchType = MATCH_CONTAINS;

    /** ALL posts, or SPECIFIC = only externalPostId. */
    @Column(name = "post_scope", nullable = false, length = 16)
    private String postScope = SCOPE_ALL;

    @Column(name = "external_post_id", length = 128)
    private String externalPostId;

    /** Snapshot of the post caption so the rule stays readable. */
    @Column(name = "post_label", length = 512)
    private String postLabel;

    /** Optional public comment reply. Supports {name} and {keyword}. */
    @Type(type = "text")
    @Column(name = "public_reply_template")
    private String publicReplyTemplate;

    /** Private DM text. Supports {name}, {keyword} and {link}. */
    @Type(type = "text")
    @Column(name = "dm_message", nullable = false)
    private String dmMessage;

    /** Optional link appended to the DM (or placed via {link}). */
    @Column(name = "dm_link", length = 1024)
    private String dmLink;

    /** Upsert the commenter into CRM leads when the rule fires. */
    @Column(name = "capture_lead", nullable = false)
    private boolean captureLead = true;

    /** Optional CRM tag added to the captured lead. */
    @Column(name = "crm_tag", length = 64)
    private String crmTag;

    /** Safeguard: max automation DMs per hour for the whole company. */
    @Column(name = "rate_limit_per_hour", nullable = false)
    private int rateLimitPerHour = 30;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
