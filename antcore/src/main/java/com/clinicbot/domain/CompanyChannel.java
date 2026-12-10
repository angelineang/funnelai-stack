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
