package com.clinicbot.domain;

import javax.persistence.*;
import java.time.Instant;

/** A request for a slot. The receptionist confirms it; the bot never does. */
@Entity
@Table(name = "booking_request", indexes = {
        @Index(name = "idx_booking_tenant_wa", columnList = "tenant_id,wa_user")
})
public class BookingRequest {

    public static final String COLLECTING = "COLLECTING";
    public static final String SENT_TO_RECEPTIONIST = "SENT_TO_RECEPTIONIST";
    public static final String CUSTOMER_EXISTING = "existing";
    public static final String CUSTOMER_NEW = "new";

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

    /** Copied from the lead when the customer gave an IC. Optional. */
    @Column(name = "ic", length = 20)
    private String ic;

    @Column(length = 255)
    private String treatment;

    @Column(name = "preferred_date", length = 64)
    private String preferredDate;

    @Column(name = "preferred_time", length = 64)
    private String preferredTime;

    @Column(name = "visit_type", length = 16)
    private String visitType;

    @Column(nullable = false, length = 32)
    private String status = COLLECTING;

    /** whatsapp when the receptionist number got a message, else dashboard. */
    @Column(name = "notified_via", length = 16)
    private String notifiedVia;

    /** Customer record this booking belongs to. Null on bookings made before phone matching. */
    @Column(name = "lead_id")
    private Long leadId;

    /** existing or new, as the system found it from stored records. Not what the customer said. */
    @Column(name = "customer_type", length = 16)
    private String customerType;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "sent_at")
    private Instant sentAt;

    public Long getId() { return id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getWaUser() { return waUser; }
    public void setWaUser(String waUser) { this.waUser = waUser; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getIc() { return ic; }
    public void setIc(String ic) { this.ic = ic; }
    public String getTreatment() { return treatment; }
    public void setTreatment(String treatment) { this.treatment = treatment; }
    public String getPreferredDate() { return preferredDate; }
    public void setPreferredDate(String preferredDate) { this.preferredDate = preferredDate; }
    public String getPreferredTime() { return preferredTime; }
    public void setPreferredTime(String preferredTime) { this.preferredTime = preferredTime; }
    public String getVisitType() { return visitType; }
    public void setVisitType(String visitType) { this.visitType = visitType; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getNotifiedVia() { return notifiedVia; }
    public void setNotifiedVia(String notifiedVia) { this.notifiedVia = notifiedVia; }
    public Long getLeadId() { return leadId; }
    public void setLeadId(Long leadId) { this.leadId = leadId; }
    public String getCustomerType() { return customerType; }
    public void setCustomerType(String customerType) { this.customerType = customerType; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSentAt() { return sentAt; }
    public void setSentAt(Instant sentAt) { this.sentAt = sentAt; }
}
