package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * One Comment-to-DM execution against one comment. The unique constraint on
 * (tenant_id, external_comment_id) is the dedupe safeguard: a comment can
 * only ever receive one automation DM, however often sync/run-now repeats.
 * Retries of a failed/rate-limited run update this same row.
 */
@Entity
@Table(name = "comment_dm_run", uniqueConstraints = {
        @UniqueConstraint(name = "uk_comment_dm_run_comment",
                columnNames = {"tenant_id", "external_comment_id"})
}, indexes = {
        @Index(name = "idx_comment_dm_run_tenant_created", columnList = "tenant_id,created_at"),
        @Index(name = "idx_comment_dm_run_rule", columnList = "rule_id,created_at")
})
@Getter
@Setter
public class CommentDmRun {

    public static final String SENT = "SENT";
    public static final String PARTIAL = "PARTIAL";
    public static final String FAILED = "FAILED";
    public static final String SKIPPED_OWN = "SKIPPED_OWN";
    public static final String RATE_LIMITED = "RATE_LIMITED";

    public static final String DELIVERY_SENT = "SENT";
    public static final String DELIVERY_FAILED = "FAILED";
    public static final String DELIVERY_SKIPPED = "SKIPPED";
    public static final String DELIVERY_NONE = "NONE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    /** Rule that fired; kept (with name snapshot) even if the rule is deleted. */
    @Column(name = "rule_id")
    private Long ruleId;

    @Column(name = "rule_name", length = 255)
    private String ruleName;

    @Column(name = "social_comment_id")
    private Long socialCommentId;

    @Column(name = "external_comment_id", nullable = false, length = 128)
    private String externalCommentId;

    @Column(name = "external_post_id", length = 128)
    private String externalPostId;

    /** FACEBOOK or INSTAGRAM. */
    @Column(nullable = false, length = 16)
    private String platform;

    @Column(name = "author_id", length = 128)
    private String authorId;

    @Column(name = "author_name", length = 255)
    private String authorName;

    @Type(type = "text")
    @Column(name = "comment_text")
    private String commentText;

    @Column(name = "matched_keyword", length = 128)
    private String matchedKeyword;

    /** SENT, PARTIAL, FAILED, SKIPPED_OWN or RATE_LIMITED. */
    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "public_reply_status", length = 16)
    private String publicReplyStatus = DELIVERY_NONE;

    @Column(name = "public_reply_external_id", length = 128)
    private String publicReplyExternalId;

    @Column(name = "dm_status", length = 16)
    private String dmStatus = DELIVERY_NONE;

    @Column(name = "dm_external_id", length = 128)
    private String dmExternalId;

    @Column(name = "dm_sent_at")
    private Instant dmSentAt;

    /** CRM lead captured for this commenter, when capture was on. */
    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "lead_created", nullable = false)
    private boolean leadCreated = false;

    /** True when Meta was mocked: nothing really went out. */
    @Column(nullable = false)
    private boolean mock = false;

    @Column(nullable = false)
    private int attempts = 0;

    @Type(type = "text")
    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
