package com.clinicbot.domain;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "portal_user")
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

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 128)
    private String displayName;

    /** Null on rows created before this column means the user can sign in. */
    @Column(name = "active")
    private Boolean active;

    /** Present only while this user is signed in. Knowledge calls must send it. */
    @Column(name = "session_token", unique = true, length = 64)
    private String sessionToken;

    /** Last portal use. An idle sign-in is cleared when this is older than the stored login kick-out. */
    @Column(name = "session_seen_at")
    private Instant sessionSeenAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Tenant getTenant() { return tenant; }
    public void setTenant(Tenant tenant) { this.tenant = tenant; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public boolean isActive() { return active == null || active.booleanValue(); }
    public void setActive(boolean active) { this.active = Boolean.valueOf(active); }
    public String getSessionToken() { return sessionToken; }
    public void setSessionToken(String sessionToken) { this.sessionToken = sessionToken; }
    public Instant getSessionSeenAt() { return sessionSeenAt; }
    public void setSessionSeenAt(Instant sessionSeenAt) { this.sessionSeenAt = sessionSeenAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
