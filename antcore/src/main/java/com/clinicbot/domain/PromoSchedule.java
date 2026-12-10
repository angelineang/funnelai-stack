package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import lombok.AccessLevel;
import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Index;
import javax.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/** One company schedule that pushes one verified promotion on the clinic WhatsApp number. */
@Entity
@Table(name = "promo_schedule", indexes = {
        @Index(name = "idx_promo_schedule_tenant", columnList = "tenant_id")
})
@Getter
@Setter
public class PromoSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "promotion_id", nullable = false)
    private Long promotionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PromoScheduleMode mode;

    /** 1-31. Months shorter than this day use the last day of that month. */
    @Column(name = "day_of_month")
    private Integer dayOfMonth;

    @Column(name = "interval_days")
    private Integer intervalDays;

    @Column(name = "run_on")
    private LocalDate runOn;

    @Column(name = "enabled", nullable = false)
    @Getter(AccessLevel.NONE)
    private Boolean enabled = Boolean.TRUE;

    @Column(name = "last_run_at")
    private Instant lastRunAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public boolean isEnabled() { return Boolean.TRUE.equals(enabled); }
}
