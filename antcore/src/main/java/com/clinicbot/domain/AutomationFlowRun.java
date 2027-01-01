package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * One execution of a chat keyword flow against one inbound message.
 * The unique constraint on (tenant_id, external_message_id) is the dedupe
 * safeguard against webhook retries: the same provider message can only run
 * a flow once (Postgres allows many NULLs, so messages without a provider id
 * rely on the service-level cooldown instead).
 */
@Entity
@Table(name = "automation_flow_run", uniqueConstraints = {
        @UniqueConstraint(name = "uk_automation_flow_run_msg",
                columnNames = {"tenant_id", "external_message_id"})
}, indexes = {
        @Index(name = "idx_automation_flow_run_tenant_created", columnList = "tenant_id,created_at"),
        @Index(name = "idx_automation_flow_run_flow_user", columnList = "flow_id,user_id,created_at")
})
@Getter
@Setter
public class AutomationFlowRun {

    public static final String COMPLETED = "COMPLETED";
    public static final String STOPPED_HANDOVER = "STOPPED_HANDOVER";
    public static final String FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    /** Flow that fired; kept (with name snapshot) even if the flow is deleted. */
    @Column(name = "flow_id")
    private Long flowId;

    @Column(name = "flow_name", length = 255)
    private String flowName;

    /** whatsapp / facebook / instagram (normalized inbound channel). */
    @Column(length = 16)
    private String channel;

    @Column(name = "user_id", length = 512)
    private String userId;

    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "external_message_id", length = 512)
    private String externalMessageId;

    @Type(type = "text")
    @Column(name = "message_text")
    private String messageText;

    @Column(name = "matched_keyword", length = 128)
    private String matchedKeyword;

    /** COMPLETED, STOPPED_HANDOVER or FAILED. */
    @Column(length = 24)
    private String status;

    /** Plain summary of what ran, e.g. "REPLY, TAG:vip, HANDOVER". */
    @Type(type = "text")
    @Column(name = "actions_summary")
    private String actionsSummary;

    @Type(type = "text")
    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
