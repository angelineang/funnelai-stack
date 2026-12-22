package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*; import java.time.Instant;
/** Generic tenant audit trail (support, export, incidents). Never stores secrets or ID values. */
@Entity @Table(name="platform_audit_log", indexes={@Index(name="idx_platform_audit_tenant",columnList="tenant_id,created_at")})
@Getter @Setter
public class PlatformAuditLog {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="tenant_id") private Long tenantId;
    @Column(name="tenant_code",length=64) private String tenantCode;
    @Column(length=160) private String actor;
    @Column(nullable=false,length=48) private String action;
    @Column(length=64) private String target;
    @Column(length=500) private String detail;
    @Column(name="created_at",nullable=false) private Instant createdAt=Instant.now();
}
