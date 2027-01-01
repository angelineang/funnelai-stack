package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/** Tenant canned reply with one body per portal language (EN/MS/ZH). */
@Entity
@Table(name = "canned_reply", indexes = {
        @Index(name = "idx_canned_tenant", columnList = "tenant_id")
})
@Getter
@Setter
public class CannedReply {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(nullable = false, length = 128)
    private String title;
    /** Optional picker shortcut, unique per tenant among active rows (checked in service). */
    @Column(length = 64)
    private String shortcut;
    @Type(type = "text") @Column(name = "body_en")
    private String bodyEn;
    @Type(type = "text") @Column(name = "body_ms")
    private String bodyMs;
    @Type(type = "text") @Column(name = "body_zh")
    private String bodyZh;
    /** Null on rows created before this column means active. */
    @Column(name = "active")
    private Boolean active;
    @Column(name = "created_by_user_id")
    private Long createdByUserId;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    public boolean isActive() { return active == null || active.booleanValue(); }
}
