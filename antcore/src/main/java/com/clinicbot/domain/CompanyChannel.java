package com.clinicbot.domain;

import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/** One company's own business login. The token never leaves the server. */
@Entity
@Table(name = "company_channel", uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "platform"}))
public class CompanyChannel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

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

    public Long getId() { return id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getPlatform() { return platform; }
    public void setPlatform(String platform) { this.platform = platform; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public String getAccountName() { return accountName; }
    public void setAccountName(String accountName) { this.accountName = accountName; }
    public String getAccessToken() { return accessToken; }
    public void setAccessToken(String accessToken) { this.accessToken = accessToken; }
    public String getPageId() { return pageId; }
    public void setPageId(String pageId) { this.pageId = pageId; }
    public String getPageAccessToken() { return pageAccessToken; }
    public void setPageAccessToken(String pageAccessToken) { this.pageAccessToken = pageAccessToken; }
    public Long getReachCount() { return reachCount; }
    public void setReachCount(Long reachCount) { this.reachCount = reachCount; }
    public Long getClickCount() { return clickCount; }
    public void setClickCount(Long clickCount) { this.clickCount = clickCount; }
    public Long getImpressionCount() { return impressionCount; }
    public void setImpressionCount(Long impressionCount) { this.impressionCount = impressionCount; }
    public Double getSpendAmount() { return spendAmount; }
    public void setSpendAmount(Double spendAmount) { this.spendAmount = spendAmount; }
    public Instant getSyncedAt() { return syncedAt; }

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

    public void setSyncedAt(Instant syncedAt) { this.syncedAt = syncedAt; }
}
