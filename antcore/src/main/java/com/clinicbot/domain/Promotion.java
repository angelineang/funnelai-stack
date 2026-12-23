package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import lombok.AccessLevel;
import javax.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

/** A promotion staff have verified, with the dates it runs. Only these may be confirmed to a customer. */
@Entity
@Table(name = "promotion", indexes = {
        @Index(name = "idx_promotion_tenant", columnList = "tenant_id")
})
@Getter
@Setter
public class Promotion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 255)
    private String title;

    /** Sent with the title. */
    @Column(length = 1000)
    private String details;

    /** Staff note. Not included in the customer message. */
    @Column(length = 1000)
    private String remarks;

    /** birthday, general, stamp, or other. Blank on older rows means general. */
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @Column(length = 16)
    private String category;

    @Column(name = "starts_on")
    private LocalDate startsOn;

    @Column(name = "ends_on")
    private LocalDate endsOn;

    /** How many stamps fill the card. Only a stamp card promo uses this. */
    @Column(name = "stamp_goal")
    private Integer stampGoal;

    /** What a full stamp card is worth. Promo is the single source for name/goal/reward. */
    @Column(name = "stamp_reward", length = 160)
    private String stampReward;

    @Column(name = "active")
    @Getter(AccessLevel.NONE)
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

    public boolean isActive() { return Boolean.TRUE.equals(active); }

    public String getCategory() {
        return PromotionCategory.known(category) ? category.trim().toLowerCase() : PromotionCategory.GENERAL;
    }

    public void setCategory(String category) {
        this.category = PromotionCategory.require(category);
    }
}
