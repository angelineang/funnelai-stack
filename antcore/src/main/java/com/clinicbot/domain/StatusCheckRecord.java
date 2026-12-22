package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*; import java.time.Instant;
/** One component probe result; uptime % is computed from these rows only (never invented). */
@Entity @Table(name="status_check_record", indexes={@Index(name="idx_status_check_comp",columnList="component,checked_at")})
@Getter @Setter
public class StatusCheckRecord {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false,length=24) private String component;
    @Column(nullable=false) private boolean up;
    @Column(name="latency_ms") private Long latencyMs;
    @Column(length=255) private String detail;
    @Column(name="checked_at",nullable=false) private Instant checkedAt=Instant.now();
}
