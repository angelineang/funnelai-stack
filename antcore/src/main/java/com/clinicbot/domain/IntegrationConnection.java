package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*; import java.time.Instant;
/** One tenant's connection to an external system. Secrets are AES-GCM encrypted (ModelKeyCrypto), never returned. Status is only CONNECTED after a real test/sync succeeds — never faked. */
@Entity @Table(name="integration_connection", indexes={@Index(name="idx_int_conn_tenant",columnList="tenant_id,provider")})
@Getter @Setter
public class IntegrationConnection {
    public static final String NOT_CONNECTED="NOT_CONNECTED", CONNECTED="CONNECTED", ERROR="ERROR", DISABLED="DISABLED";
    public static final String GOOGLE_SHEETS="google_sheets", SHOPIFY="shopify", WOOCOMMERCE="woocommerce", HUBSPOT="hubspot", ZAPIER="zapier", MAKE="make", WEBHOOK="webhook", META_CAPI="meta_capi", TIKTOK_EVENTS="tiktok_events";
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="tenant_id",nullable=false) private Long tenantId;
    @Column(nullable=false,length=32) private String provider;
    @Column(length=160) private String displayName;
    @Column(nullable=false,length=24) private String status=NOT_CONNECTED;
    @Column(nullable=false) private boolean enabled=true;
    /** Non-secret config JSON (shop domain, site url, spreadsheet id, webhook url, events...). */
    @Column(name="config_json",columnDefinition="text") private String configJson;
    /** Encrypted JSON of secret fields (tokens/keys). enc:v0/v1 form only. */
    @Column(name="secret_encrypted",columnDefinition="text") private String secretEncrypted;
    /** Encrypted signing secret for outbound webhook HMAC + inbound verification. */
    @Column(name="webhook_secret_encrypted",columnDefinition="text") private String webhookSecretEncrypted;
    @Column(name="last_test_at") private Instant lastTestAt;
    @Column(name="last_sync_at") private Instant lastSyncAt;
    @Column(name="last_error",length=1000) private String lastError;
    @Column(name="created_at",nullable=false) private Instant createdAt=Instant.now();
    @Column(name="updated_at",nullable=false) private Instant updatedAt=Instant.now();
}
