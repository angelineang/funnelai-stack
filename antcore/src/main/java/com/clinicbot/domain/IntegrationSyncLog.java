package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*; import java.time.Instant;
/** Every test/sync/webhook attempt, success or failure. Failed rows keep payload+action so they can be retried. */
@Entity @Table(name="integration_sync_log", indexes={@Index(name="idx_int_log_tenant",columnList="tenant_id,created_at"),@Index(name="idx_int_log_conn",columnList="connection_id,created_at")})
@Getter @Setter
public class IntegrationSyncLog {
    public static final String SUCCESS="SUCCESS", FAILED="FAILED";
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="tenant_id",nullable=false) private Long tenantId;
    @Column(name="connection_id") private Long connectionId;
    @Column(length=32) private String provider;
    @Column(length=16) private String direction; // outbound, inbound, sync, test
    @Column(length=64) private String action;    // test, sync_orders, export_leads, event:lead.created ...
    @Column(nullable=false,length=16) private String status;
    @Column(length=1000) private String message;
    @Column(name="record_count") private Integer recordCount;
    /** Retry payload (event JSON / sync params). Never contains secrets. */
    @Column(name="payload_json",columnDefinition="text") private String payloadJson;
    /** P2 retry queue/audit. Null on old rows = attempt 1, no auto-retry scheduled. */
    @Column(name="attempt_count") private Integer attemptCount;
    @Column(name="next_retry_at") private Instant nextRetryAt;
    /** Stable id for one event across retries (receiver/Meta/TikTok dedupe). */
    @Column(name="event_id",length=128) private String eventId;
    @Column(name="created_at",nullable=false) private Instant createdAt=Instant.now();
}
