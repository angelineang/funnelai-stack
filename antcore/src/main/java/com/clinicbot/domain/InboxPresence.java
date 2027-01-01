package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/**
 * Short-lived collision presence: one row per staff member per conversation.
 * Rows expire (viewing 45s, typing 12s) and are ignored/deleted after expiry,
 * so a closed tab never leaves a permanent "someone is here" warning.
 */
@Entity
@Table(name = "inbox_presence",
        uniqueConstraints = @UniqueConstraint(name = "uq_inbox_presence",
                columnNames = {"tenant_id", "wa_user", "user_id"}),
        indexes = @Index(name = "idx_inbox_presence_tenant_wa", columnList = "tenant_id,wa_user"))
@Getter
@Setter
public class InboxPresence {
    public static final String VIEWING = "viewing";
    public static final String TYPING = "typing";

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "wa_user", nullable = false, length = 191)
    private String waUser;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "user_name", length = 128)
    private String userName;
    @Column(nullable = false, length = 16)
    private String state = VIEWING;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt = Instant.now();
    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
