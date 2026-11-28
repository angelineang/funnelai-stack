package com.clinicbot.domain;

import javax.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

/** A promotion staff have verified, with the dates it runs. Only these may be confirmed to a customer. */
@Entity
@Table(name = "promotion", indexes = {
        @Index(name = "idx_promotion_tenant", columnList = "tenant_id")
})
public class Promotion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(length = 1000)
    private String details;

    @Column(name = "starts_on")
    private LocalDate startsOn;

    @Column(name = "ends_on")
    private LocalDate endsOn;

    @Column(name = "active")
    private Boolean active = Boolean.TRUE;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public boolean runsOn(LocalDate day) {
        if (!Boolean.TRUE.equals(active)) {
            return false;
        }
        if (startsOn != null && day.isBefore(startsOn)) {
            return false;
        }
        return endsOn == null || !day.isAfter(endsOn);
    }

    public Long getId() { return id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
    public LocalDate getStartsOn() { return startsOn; }
    public void setStartsOn(LocalDate startsOn) { this.startsOn = startsOn; }
    public LocalDate getEndsOn() { return endsOn; }
    public void setEndsOn(LocalDate endsOn) { this.endsOn = endsOn; }
    public boolean isActive() { return Boolean.TRUE.equals(active); }
    public void setActive(boolean active) { this.active = active; }
    public Instant getCreatedAt() { return createdAt; }
}
