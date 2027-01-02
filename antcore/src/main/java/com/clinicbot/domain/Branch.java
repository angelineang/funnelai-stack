package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/**
 * One outlet/branch of a company (tenant). Every company has exactly one
 * default branch, auto-created for existing tenants. Rows elsewhere carry a
 * nullable branch_id: null means company-wide / legacy, treated as the
 * default branch for visibility and reports.
 */
@Entity
@Table(name = "company_branch",
        uniqueConstraints = @UniqueConstraint(name = "uq_branch_tenant_code", columnNames = {"tenant_id", "code"}),
        indexes = @Index(name = "idx_branch_tenant", columnList = "tenant_id"))
@Getter
@Setter
public class Branch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 160)
    private String name;

    /** URL-safe slug, unique within the company. */
    @Column(nullable = false, length = 64)
    private String code;

    @Column(length = 160)
    private String area;

    @Column(name = "opening_hours", length = 160)
    private String openingHours;

    @Column(name = "inherit_knowledge_pricing", nullable = false)
    private boolean inheritKnowledgePricing = true;

    @Column(name = "whatsapp_enabled", nullable = false)
    private boolean whatsappEnabled = true;

    @Column(name = "widget_enabled", nullable = false)
    private boolean widgetEnabled = true;

    @Column(length = 500)
    private String address;

    @Column(length = 32)
    private String phone;

    @Column(length = 32)
    private String whatsapp;

    @Column(nullable = false, length = 64)
    private String timezone = "Asia/Kuala_Lumpur";

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "is_default", nullable = false)
    private boolean defaultBranch;

    /** Max concurrent bookings at this branch. Null = weekday/tenant/roster capacity. */
    @Column(name = "booking_capacity_per_slot")
    private Integer bookingCapacityPerSlot;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
