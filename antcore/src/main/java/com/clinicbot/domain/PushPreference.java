package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/**
 * Per-user push notification switches. One row per portal user; a missing
 * row means every type is on (the user still has to enable push on a device).
 */
@Entity
@Table(name = "push_preference")
@Getter
@Setter
public class PushPreference {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @Column(name = "handover_enabled", nullable = false)
    private boolean handoverEnabled = true;

    @Column(name = "new_lead_enabled", nullable = false)
    private boolean newLeadEnabled = true;

    @Column(name = "booking_enabled", nullable = false)
    private boolean bookingEnabled = true;

    /** Payment push. Nullable so old rows migrate; null means on. */
    @Column(name = "payment_enabled")
    private Boolean paymentEnabled;

    /** Notification language: en, ms or zh. */
    @Column(length = 8)
    private String lang = "en";

    public boolean isPaymentEnabled() {
        return paymentEnabled == null || paymentEnabled.booleanValue();
    }

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
