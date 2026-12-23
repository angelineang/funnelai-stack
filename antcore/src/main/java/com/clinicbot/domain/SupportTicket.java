package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*; import java.time.Instant;
/** A tenant's support request to the Antcore team. SLA dues are frozen at creation from plan+priority. */
@Entity @Table(name="support_ticket", indexes={@Index(name="idx_support_ticket_tenant",columnList="tenant_id,created_at"),@Index(name="idx_support_ticket_status",columnList="status,priority")})
@Getter @Setter
public class SupportTicket {
    public static final String OPEN="OPEN", IN_PROGRESS="IN_PROGRESS", WAITING_CUSTOMER="WAITING_CUSTOMER", RESOLVED="RESOLVED", CLOSED="CLOSED";
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="tenant_id",nullable=false) private Long tenantId;
    @Column(name="tenant_code",length=64) private String tenantCode;
    @Column(name="created_by",length=160) private String createdBy;
    @Column(nullable=false,length=200) private String subject;
    @Column(nullable=false,length=32) private String category="general";
    @Column(nullable=false,length=16) private String priority="normal";
    @Column(nullable=false,length=24) private String status=OPEN;
    @Column(length=16) private String plan;
    @Column(length=160) private String assignee;
    @Column(name="first_response_due_at") private Instant firstResponseDueAt;
    @Column(name="resolution_due_at") private Instant resolutionDueAt;
    @Column(name="first_responded_at") private Instant firstRespondedAt;
    @Column(name="resolved_at") private Instant resolvedAt;
    /** SLA breach escalation: level 1 = first-response breached, 2 = resolution breached. Escalates once per level. */
    @Column(name="escalated") private Boolean escalated;
    @Column(name="escalation_level") private Integer escalationLevel;
    @Column(name="escalated_at") private Instant escalatedAt;
    @Column(name="created_at",nullable=false) private Instant createdAt=Instant.now();
    @Column(name="updated_at",nullable=false) private Instant updatedAt=Instant.now();
}
