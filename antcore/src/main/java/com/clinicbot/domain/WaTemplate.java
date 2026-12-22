package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * One WhatsApp message template for a tenant. Synced from Meta when a WABA id
 * is configured; a locally created row stays LOCAL_DRAFT/PENDING until Meta
 * approves it. Only APPROVED templates may be broadcast.
 */
@Entity
@Table(name = "wa_template", uniqueConstraints = @UniqueConstraint(
        name = "uk_wa_template", columnNames = {"tenant_id", "name", "language"}),
        indexes = {@Index(name = "idx_wa_template_tenant", columnList = "tenant_id")})
@Getter
@Setter
public class WaTemplate {

    public static final String APPROVED = "APPROVED";
    public static final String PENDING = "PENDING";
    public static final String REJECTED = "REJECTED";
    public static final String PAUSED = "PAUSED";
    public static final String DISABLED = "DISABLED";
    public static final String LOCAL_DRAFT = "LOCAL_DRAFT";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false, length = 16)
    private String language = "en";

    /** MARKETING, UTILITY or AUTHENTICATION (Meta category, drives the fee). */
    @Column(nullable = false, length = 32)
    private String category = "MARKETING";

    @Column(nullable = false, length = 32)
    private String status = LOCAL_DRAFT;

    @Type(type = "text")
    @Column(name = "header_text")
    private String headerText;

    @Type(type = "text")
    @Column(name = "body_text")
    private String bodyText;

    @Type(type = "text")
    @Column(name = "footer_text")
    private String footerText;

    /** Quick-reply button labels, one per line. */
    @Type(type = "text")
    @Column(name = "buttons")
    private String buttons;

    @Column(name = "meta_template_id", length = 64)
    private String metaTemplateId;

    @Type(type = "text")
    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "synced_at")
    private Instant syncedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    public boolean isApproved() {
        return APPROVED.equals(status);
    }

    /** Highest {{n}} placeholder in the body (0 when the body is fixed text). */
    public int variableCount() {
        return countVariables(bodyText);
    }

    public static int countVariables(String body) {
        if (body == null) {
            return 0;
        }
        int max = 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\{\\{(\\d+)\\}\\}").matcher(body);
        while (m.find()) {
            max = Math.max(max, Integer.parseInt(m.group(1)));
        }
        return max;
    }
}
