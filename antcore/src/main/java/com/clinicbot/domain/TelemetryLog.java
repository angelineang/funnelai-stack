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

    @Column(name = "tenant_id")
    private Long tenantId;

    /** Company code when known (path or actor tenant). */
    @Column(name = "tenant_code", length = 64)
    private String tenantCode;

    /** Who made the change — portal email/username, or system. */
    @Column(name = "actor", length = 255)
    private String actor;

    /** CONFIG, EVENT, OUTBOUND, or INBOUND. */
    @Column(nullable = false, length = 16)
    private String category;

    /**
     * Product area: settings, channel, social, whatsapp, messenger, telegram,
     * inbox, booking, funnel, payment, admin, portal.
     */
    @Column(name = "module", length = 32)
    private String module;

    /** Short verb, e.g. PUT /api/settings/... or whatsapp.sendText. */
    @Column(nullable = false, length = 64)
    private String action;

    /** Request path or channel target summary. */
    @Column(nullable = false, length = 512)
    private String resource;

    /** HTTP method, or IN/OUT for channel traffic. */
    @Column(name = "http_method", length = 16)
    private String httpMethod;

    /** Redacted request summary (no secrets). */
    @Type(type = "text")
    @Column(name = "detail")
    private String detail;

    @Column(name = "status_code")
    private Integer statusCode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
