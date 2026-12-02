package com.clinicbot.domain;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Index;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;
import java.time.Instant;

/** Last time a lead was sent one promotion. Stops a repeat inside the same schedule period. */
@Entity
@Table(name = "promo_send",
        uniqueConstraints = @UniqueConstraint(name = "uk_promo_send_sched_lead", columnNames = {"schedule_id", "lead_id"}),
        indexes = @Index(name = "idx_promo_send_promo_lead", columnList = "tenant_id,promotion_id,lead_id"))
public class PromoSend {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "schedule_id", nullable = false)
    private Long scheduleId;

    @Column(name = "promotion_id", nullable = false)
    private Long promotionId;

    @Column(name = "lead_id", nullable = false)
    private Long leadId;

    @Column(name = "last_sent_at", nullable = false)
    private Instant lastSentAt = Instant.now();

    public Long getId() { return id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public Long getScheduleId() { return scheduleId; }
    public void setScheduleId(Long scheduleId) { this.scheduleId = scheduleId; }
    public Long getPromotionId() { return promotionId; }
    public void setPromotionId(Long promotionId) { this.promotionId = promotionId; }
    public Long getLeadId() { return leadId; }
    public void setLeadId(Long leadId) { this.leadId = leadId; }
    public Instant getLastSentAt() { return lastSentAt; }
    public void setLastSentAt(Instant lastSentAt) { this.lastSentAt = lastSentAt; }
}
