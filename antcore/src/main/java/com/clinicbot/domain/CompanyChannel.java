package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import lombok.AccessLevel;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/** One company's own business login. The token never leaves the server. */
@Entity
@Table(name = "company_channel", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "platform"}))
@Getter
@Setter
public class CompanyChannel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;
    // DB default required: ddl-auto update cannot add a NOT NULL column
    // without one to a table that already has rows (dashboard 500).
    @Column(nullable=false, columnDefinition="boolean not null default true") private boolean active = true;

    @Column(nullable = false, length = 16)
    private String platform;

    @Column(name = "account_id", length = 128)
    private String accountId;

    @Column(name = "account_name", length = 200)
    private String accountName;

    @Type(type = "text")
    @Column(name = "access_token")
    private String accessToken;

    /** Facebook Page id used for Messenger. Separate from an ad account id. */
    @Column(name = "page_id", length = 128)
    private String pageId;

    /** Page access token returned when this company connected Facebook. */
    @Type(type = "text")
    @Column(name = "page_access_token")
    private String pageAccessToken;

    @Column(name = "reach_count")
    private Long reachCount;

    @Column(name = "click_count")
    private Long clickCount;

    @Column(name = "impression_count")
    private Long impressionCount;

    @Column(name = "spend_amount")
    private Double spendAmount;

    @Column(name = "synced_at")
    private Instant syncedAt;

    /** Insights pull outcome: ok, error, or null when never pulled. Shown in Funnel Builder. */
    @Column(name = "insights_status", length = 16)
    private String insightsStatus;

    /** Sanitised insights error (never a token). Null when the last pull worked. */
    @Type(type = "text")
    @Column(name = "insights_error")
    private String insightsError;

    /** Comma-separated Meta permissions actually granted at connect (/me/permissions). Null = never checked. */
    @Type(type = "text")
    @Column(name = "granted_scopes")
    private String grantedScopes;

    /** Why a paired channel is not connected / disconnected note. Never a token. */
    @Type(type = "text")
    @Column(name = "connection_note")
    private String connectionNote;

    /** Last Instagram DM sync outcome summary (fetched/imported/error). Never a token. */
    @Type(type = "text")
    @Column(name = "last_sync_note")
    private String lastSyncNote;

    /** Period the stored counters cover, e.g. days_28 or last_30d. */
    @Column(name = "insights_period", length = 32)
    private String insightsPeriod;

    /** Cached FB/IG insights snapshot JSON (30d vs previous 30d + daily series). */
    @Type(type = "text")
    @Column(name = "insights_cache_json")
    private String insightsCacheJson;

    /** A saved display name is not a login. Connect stores a token. */
    public boolean hasLogin() {
        return present(accessToken) || present(pageAccessToken);
    }

    private static boolean present(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return trimmed.length() > 0 && !"changeme".equalsIgnoreCase(trimmed);
    }

}
