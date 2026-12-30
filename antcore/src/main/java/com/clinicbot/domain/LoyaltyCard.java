package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;

import java.time.Instant;

/** Stamp balance for one customer, one collection, and one month. */
@Entity
@Table(name = "loyalty_card", uniqueConstraints = @UniqueConstraint(
        name = "uk_loyalty_card",
        columnNames = {"tenant_id", "wa_user", "program_id", "year_month"}
))
@Getter
@Setter
public class LoyaltyCard {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "wa_user", nullable = false, length = 64)
    private String waUser;

    /** Shared customer identity; wa_user stays the primary lead's key. */
    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "program_id", nullable = false, length = 32)
    private String programId;

    /** YYYY-MM in Asia/Kuala_Lumpur. */
    @Column(name = "year_month", nullable = false, length = 7)
    private String yearMonth;

    @Column(nullable = false)
    private int stamps;

    /** active, redeemed, or expired. Blank means active. Legacy rows may say claimed. */
    @Column(length = 16)
    private String status;

    /** When the customer redeemed this card. Null while active. */
    @Column(name = "redeemed_at")
    private Instant redeemedAt;

    /** How it was redeemed: customer_message or staff. */
    @Column(name = "redeemed_source", length = 32)
    private String redeemedSource;
}
