package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * A WhatsApp broadcast: one approved template sent to one opted-in audience
 * segment. A campaign may carry a linked promo event (the offer/stamp
 * definition stays in Promotion; the campaign is only the sending of it).
 */
@Entity
@Table(name = "wa_campaign", uniqueConstraints = @UniqueConstraint(
        name = "uk_wa_campaign_client_req", columnNames = {"tenant_id", "client_request_id"}),
        indexes = {@Index(name = "idx_wa_campaign_tenant", columnList = "tenant_id,created_at"),
                @Index(name = "idx_wa_campaign_due", columnList = "status,scheduled_at")})
@Getter
@Setter
public class WaCampaign {

    public static final String DRAFT = "DRAFT";
    public static final String SCHEDULED = "SCHEDULED";
    public static final String SENDING = "SENDING";
    public static final String SENT = "SENT";
    public static final String PARTIAL = "PARTIAL";
    public static final String FAILED = "FAILED";
    public static final String CANCELLED = "CANCELLED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 255)
    private String name;

    /** Linked promo event (offer/stamp definition). Null for a plain broadcast. */
    @Column(name = "promotion_id")
    private Long promotionId;

    @Column(name = "template_id")
    private Long templateId;

    /** Snapshots so history stays readable if the template is later edited. */
    @Column(name = "template_name", length = 128)
    private String templateName;

    @Column(name = "template_language", length = 16)
    private String templateLanguage;

    @Column(length = 32)
    private String category;

    /** Audience segment as JSON: channel/stage/tag/optIn/converted/stamp. */
    @Type(type = "text")
    @Column(name = "segment_json")
    private String segmentJson;

    /** Template variable values as a JSON array; "{name}" = recipient name. */
    @Type(type = "text")
    @Column(name = "variables_json")
    private String variablesJson;

    @Column(nullable = false, length = 32)
    private String status = DRAFT;

    @Column(name = "scheduled_at")
    private Instant scheduledAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "recipient_count")
    private Integer recipientCount;

    /** Estimated Meta fee in RM at confirm time (recipients x category rate). */
    @Column(name = "estimated_cost_rm")
    private Double estimatedCostRm;

    /** Revenue staff record against this campaign, on top of recipient revenue. */
    @Column(name = "manual_revenue_rm")
    private Double manualRevenueRm;

    /** Idempotency key from the portal: a double-click creates one campaign. */
    @Column(name = "client_request_id", length = 64)
    private String clientRequestId;

    @Type(type = "text")
    @Column(name = "last_error")
    private String lastError;

    /**
     * Drip sequence link. Null on a normal campaign and on step 1 (the root);
     * follow-up steps point at the root campaign. All nullable so campaigns
     * created before drip existed read back unchanged.
     */
    @Column(name = "parent_campaign_id")
    private Long parentCampaignId;

    /** 1 = first send, 2..n = drip follow-ups. Null on pre-drip rows. */
    @Column(name = "drip_step")
    private Integer dripStep;

    /** Days after the first send this step fires. Null/0 on step 1. */
    @Column(name = "drip_delay_days")
    private Integer dripDelayDays;

    /** Owner/admin who confirmed the send (preview + recipient count). */
    @Column(name = "confirmed_by", length = 191)
    private String confirmedBy;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
