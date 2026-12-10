package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "hire_request")
@Getter
@Setter
public class HireRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "listing_id", nullable = false)
    private Long listingId;

    @Column(name = "listing_code", nullable = false, length = 64)
    private String listingCode;

    @Column(name = "person_name", nullable = false, length = 128)
    private String personName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private HireStatus status = HireStatus.REQUESTED;

    /** A request is not a charge. This stays false. */
    @Column(name = "payment_taken", nullable = false)
    private boolean paymentTaken = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

}
