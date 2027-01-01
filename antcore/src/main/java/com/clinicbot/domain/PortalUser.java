package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import lombok.AccessLevel;
import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "portal_user")
@Getter
@Setter
public class PortalUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    /** Sign-in name. Empty when this account signs in with an email only. */
    @Column(name = "username", unique = true, length = 255)
    private String username;

    /** Google address allowed to open this same account. Blank means Google sign-in uses email only. */
    @Column(name = "google_email", unique = true, length = 255)
    private String googleEmail;

    /** Contact phone / WhatsApp. Null on old rows. */
    @Column(name = "contact_phone", length = 32)
    private String contactPhone;

    @Column(name = "billing_contact_name", length = 128)
    private String billingContactName;
    @Column(name = "billing_contact_email", length = 255)
    private String billingContactEmail;
    @Column(name = "billing_contact_phone", length = 32)
    private String billingContactPhone;
    @Column(name = "notify_email")
    private Boolean notifyEmail;
    @Column(name = "notify_whatsapp")
    private Boolean notifyWhatsapp;
    @Column(name = "preferred_language", length = 8)
    private String preferredLanguage;
    @Column(name = "preferred_timezone", length = 64)
    private String preferredTimezone;
    @Column(name = "preferred_currency", length = 8)
    private String preferredCurrency;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 128)
    private String displayName;

    /** Null on rows created before this column means the user can sign in. */
    @Column(name = "active")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean active;

    /** Present only while this user is signed in. Knowledge calls must send it. */
    @Column(name = "session_token", unique = true, length = 64)
    private String sessionToken;

    /** Last portal use. An idle sign-in is cleared when this is older than the stored login kick-out. */
    @Column(name = "session_seen_at")
    private Instant sessionSeenAt;

    /** SHA-256 of the current forgot-password link. Blank when no reset is waiting. */
    @Column(name = "password_reset_hash", unique = true, length = 64)
    private String passwordResetHash;

    /** The forgot-password link stops working after this moment. */
    @Column(name = "password_reset_expires")
    private Instant passwordResetExpires;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public boolean isActive() { return active == null || active.booleanValue(); }
    public void setActive(boolean active) { this.active = Boolean.valueOf(active); }
}
