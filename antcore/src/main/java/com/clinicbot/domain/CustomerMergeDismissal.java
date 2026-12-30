package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import javax.persistence.*;
import java.time.Instant;

/** Staff said "not the same person" for this lead pair; never suggest again. */
@Entity
@Table(name = "customer_merge_dismissal", uniqueConstraints = @UniqueConstraint(
        name = "uk_customer_merge_dismissal", columnNames = {"tenant_id", "lead_a_id", "lead_b_id"}))
@Getter
@Setter
public class CustomerMergeDismissal {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "lead_a_id", nullable = false)
    private Long leadAId;
    @Column(name = "lead_b_id", nullable = false)
    private Long leadBId;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
