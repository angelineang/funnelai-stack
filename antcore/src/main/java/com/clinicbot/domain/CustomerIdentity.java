package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import javax.persistence.*;
import java.time.Instant;

/** One real person across channels (Facebook / WhatsApp / Instagram / website).
 *  Channel leads point here via lead.customer_id; stamp card, memory, bookings
 *  and payments resolve through this identity so one person has one card. */
@Entity
@Table(name = "customer_identity", indexes = {
        @Index(name = "idx_customer_identity_tenant_phone", columnList = "tenant_id,phone"),
        @Index(name = "idx_customer_identity_tenant_email", columnList = "tenant_id,email")
})
@Getter
@Setter
public class CustomerIdentity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "display_name", length = 128)
    private String displayName;
    /** Canonical digits with country code, when known. */
    @Column(length = 32)
    private String phone;
    @Column(length = 191)
    private String email;
    /** Lead whose wa_user keys the shared stamp card / memory. */
    @Column(name = "primary_lead_id")
    private Long primaryLeadId;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
