package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * One recipient of one campaign. The unique (campaign, wa_user) pair is the
 * duplicate-send guard; the wamid links Meta delivery/read webhooks back here.
 */
@Entity
@Table(name = "wa_campaign_recipient", uniqueConstraints = @UniqueConstraint(
        name = "uk_wa_recipient", columnNames = {"campaign_id", "wa_user"}),
        indexes = {@Index(name = "idx_wa_recipient_wamid", columnList = "wamid"),
                @Index(name = "idx_wa_recipient_tenant_wa", columnList = "tenant_id,wa_user")})
@Getter
@Setter
public class WaCampaignRecipient {

    public static final String QUEUED = "QUEUED";
    /** Claimed by one sender instance; a crash here never re-sends. */
    public static final String SENDING = "SENDING";
    public static final String SENT = "SENT";
    public static final String DELIVERED = "DELIVERED";
    public static final String READ = "READ";
    public static final String REPLIED = "REPLIED";
    public static final String FAILED = "FAILED";
    public static final String SKIPPED_OPTOUT = "SKIPPED_OPTOUT";
    public static final String SKIPPED_NO_PHONE = "SKIPPED_NO_PHONE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false)
    private Long campaignId;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "lead_id")
    private Long leadId;

    /** WhatsApp number digits the template was sent to. */
    @Column(name = "wa_user", nullable = false, length = 64)
    private String waUser;

    @Column(length = 128)
    private String name;

    @Column(nullable = false, length = 32)
    private String status = QUEUED;

    @Column(length = 128)
    private String wamid;

    @Type(type = "text")
    @Column(name = "error")
    private String error;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Column(name = "read_at")
    private Instant readAt;

    /** First inbound reply after the campaign send (opens the 24h window). */
    @Column(name = "replied_at")
    private Instant repliedAt;

    /** Staff-marked conversion (booking/purchase) credited to this recipient. */
    @Column(name = "converted_at")
    private Instant convertedAt;

    @Column(name = "revenue_rm")
    private Double revenueRm;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
