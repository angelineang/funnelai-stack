package com.clinicbot.domain;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "lead", indexes = {
        @Index(name = "idx_lead_tenant_wa", columnList = "tenant_id,wa_user")
})
public class Lead {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "wa_user", nullable = false, length = 64)
    private String waUser;

    @Column(length = 128)
    private String name;

    @Column(length = 64)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private LeadStatus status = LeadStatus.NEW;

    @Column(name = "interest_treatment", length = 255)
    private String interestTreatment;

    @Column(length = 128)
    private String campaign;

    @Column(name = "preferred_slot", length = 128)
    private String preferredSlot;

    @Column(name = "converted", nullable = false)
    private boolean converted = false;

    @Column(name = "last_message_at")
    private Instant lastMessageAt = Instant.now();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getWaUser() { return waUser; }
    public void setWaUser(String waUser) { this.waUser = waUser; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public LeadStatus getStatus() { return status; }
    public void setStatus(LeadStatus status) { this.status = status; }
    public String getInterestTreatment() { return interestTreatment; }
    public void setInterestTreatment(String interestTreatment) { this.interestTreatment = interestTreatment; }
    public String getCampaign() { return campaign; }
    public void setCampaign(String campaign) { this.campaign = campaign; }
    public String getPreferredSlot() { return preferredSlot; }
    public void setPreferredSlot(String preferredSlot) { this.preferredSlot = preferredSlot; }
    public boolean isConverted() { return converted; }
    public void setConverted(boolean converted) { this.converted = converted; }
    public Instant getLastMessageAt() { return lastMessageAt; }
    public void setLastMessageAt(Instant lastMessageAt) { this.lastMessageAt = lastMessageAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
