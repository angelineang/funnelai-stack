package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*; import java.time.Instant;
/** Public API key. Only the SHA-256 hash is stored; the raw key is shown once at creation. */
@Entity @Table(name="public_api_key", indexes={@Index(name="idx_api_key_tenant",columnList="tenant_id,created_at")})
@Getter @Setter
public class PublicApiKey {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="tenant_id",nullable=false) private Long tenantId;
    @Column(nullable=false,length=120) private String name;
    @Column(nullable=false,length=24) private String prefix;
    @Column(name="key_hash",nullable=false,length=128) private String keyHash;
    @Column(nullable=false,length=255) private String scopes; // csv: leads:read,leads:write,bookings:read,bookings:write
    @Column(name="rate_limit_per_min",nullable=false) private int rateLimitPerMin=60;
    @Column(name="last_used_at") private Instant lastUsedAt;
    @Column(name="revoked_at") private Instant revokedAt;
    @Column(name="created_at",nullable=false) private Instant createdAt=Instant.now();
}
