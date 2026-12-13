package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/** One config change, portal event, or channel inbound/outbound on antcore. */
@Entity
@Table(name = "telemetry_log", indexes = {
        @Index(name = "idx_telemetry_tenant_created", columnList = "tenant_id,created_at"),
        @Index(name = "idx_telemetry_category", columnList = "tenant_id,category"),
        @Index(name = "idx_telemetry_module", columnList = "tenant_id,module")
})
@Getter
@Setter
public class TelemetryLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Correlation id shared by API_REQ / API_RES hops for one message or portal call.
     * Shown in the UI instead of the row id.
     */
    @Column(name = "message_id", length = 64)
    private String messageId;

    @Column(name = "tenant_id")
    private Long tenantId;

    /** Company code when known (path or actor tenant). */
    @Column(name = "tenant_code", length = 64)
    private String tenantCode;

    /** Who made the change — portal email/username, or system. */
    @Column(name = "actor", length = 255)
    private String actor;

    /** API_REQ, API_RES (preferred), or legacy CONFIG / EVENT / OUTBOUND / INBOUND. */
    @Column(nullable = false, length = 16)
    private String category;

    /**
     * Product area: settings, channel, social, whatsapp, messenger, telegram,
     * inbox, booking, funnel, payment, admin, portal.
     */
    @Column(name = "module", length = 32)
    private String module;

    /**
     * API name / operation, e.g. PUT /api/settings/... or POST graph.facebook.com/.../comments.
     * Created as varchar(64). {@code telemetry-action-width.sql} widens the live column to 128.
     */
    @Column(nullable = false, length = 128)
    private String action;

    /** Request path or channel target summary. */
    @Column(nullable = false, length = 512)
    private String resource;

    /** HTTP method, or IN/OUT for channel traffic. */
    @Column(name = "http_method", length = 16)
    private String httpMethod;

    /** Redacted request/response summary (no secrets). */
    @Type(type = "text")
    @Column(name = "detail")
    private String detail;

    @Column(name = "status_code")
    private Integer statusCode;

    /** Provider or HTTP error code when the hop failed. */
    @Column(name = "error_code", length = 64)
    private String errorCode;

    /** Short human-readable failure reason. */
    @Column(name = "error_reason", length = 512)
    private String errorReason;

    /** Where the error came from: antcore, meta, openai, runway, … */
    @Column(name = "error_source", length = 64)
    private String errorSource;

    /** Client / device IP for the antcore hop (X-Forwarded-For or remote addr). */
    @Column(name = "device_ip", length = 64)
    private String deviceIp;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
