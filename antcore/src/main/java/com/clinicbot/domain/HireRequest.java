package com.clinicbot.domain;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "hire_request")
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

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public Long getListingId() { return listingId; }
    public void setListingId(Long listingId) { this.listingId = listingId; }
    public String getListingCode() { return listingCode; }
    public void setListingCode(String listingCode) { this.listingCode = listingCode; }
    public String getPersonName() { return personName; }
    public void setPersonName(String personName) { this.personName = personName; }
    public HireStatus getStatus() { return status; }
    public void setStatus(HireStatus status) { this.status = status; }
    public boolean isPaymentTaken() { return paymentTaken; }
    public void setPaymentTaken(boolean paymentTaken) { this.paymentTaken = paymentTaken; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
