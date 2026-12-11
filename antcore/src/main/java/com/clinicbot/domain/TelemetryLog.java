package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/** One settings/config change or portal event on antcore. */
@Entity
@Table(name = "telemetry_log", indexes = {
        @Index(name = "idx_telemetry_tenant_created", columnList = "tenant_id,created_at"),
        @Index(name = "idx_telemetry_category", columnList = "tenant_id,category")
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

    /** CONFIG or EVENT. */
    @Column(nullable = false, length = 16)
    private String category;

    /** Short verb, e.g. PUT /api/settings/intake/nuvo. */
    @Column(nullable = false, length = 64)
    private String action;

    /** Request path. */
    @Column(nullable = false, length = 512)
    private String resource;

    /** HTTP method. */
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
