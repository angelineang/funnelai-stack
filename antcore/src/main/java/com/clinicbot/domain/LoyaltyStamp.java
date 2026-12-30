package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.Instant;

/** One stamp added to a customer's card. */
@Entity
@Table(name = "loyalty_stamp")
@Getter
@Setter
public class LoyaltyStamp {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "wa_user", nullable = false, length = 64)
    private String waUser;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "stamps_after", nullable = false)
    private int stampsAfter;

    /** Which collection this stamp belongs to. Null on rows from the single-card version. */
    @Column(name = "program_id", length = 32)
    private String programId;

    /** stamp or redeem. Older rows are stamps. */
    @Column(length = 16)
    private String kind;

    /** YYYY-MM in Asia/Kuala_Lumpur. */
    @Column(name = "year_month", length = 7)
    private String yearMonth;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
