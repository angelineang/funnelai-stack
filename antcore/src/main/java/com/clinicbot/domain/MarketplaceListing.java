package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;

@Entity
@Table(name = "marketplace_listing", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"tenant_id", "code"})
})
@Getter
@Setter
public class MarketplaceListing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 64)
    private String code;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false, length = 128)
    private String role;

    @Column(nullable = false, length = 8)
    private String rating;

    @Column(name = "price_per_hour_rm", nullable = false)
    private int pricePerHourRm;

    @Type(type = "text")
    @Column(nullable = false)
    private String skills;

    @Type(type = "text")
    @Column
    private String languages;

    @Column(nullable = false)
    private boolean available = true;

    /** sample marks a client-mock listing, not a live verified person. */
    @Column(nullable = false, length = 16)
    private String source = "sample";

}
