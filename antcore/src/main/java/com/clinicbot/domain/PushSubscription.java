package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/** One browser/device Web Push subscription belonging to one portal user. */
@Entity
@Table(name = "push_subscription", indexes = {
        @Index(name = "idx_push_sub_tenant", columnList = "tenant_id"),
        @Index(name = "idx_push_sub_user", columnList = "user_id")
})
@Getter
@Setter
public class PushSubscription {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** Push service endpoint URL. Unique per browser subscription. */
    @Column(nullable = false, unique = true, length = 1024)
    private String endpoint;

    /** Base64url client P-256 public key from PushSubscription.getKey("p256dh"). */
    @Column(nullable = false, length = 255)
    private String p256dh;

    /** Base64url client auth secret from PushSubscription.getKey("auth"). */
    @Column(nullable = false, length = 255)
    private String auth;

    @Column(name = "user_agent", length = 512)
    private String userAgent;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "last_seen_at")
    private Instant lastSeenAt = Instant.now();
}
