package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * A request for a slot. When auto-confirm finds a free slot the status becomes CONFIRMED;
 * otherwise it is sent to the receptionist as SENT_TO_RECEPTIONIST.
 */
@Entity
@Table(name = "booking_request", indexes = {
        @Index(name = "idx_booking_tenant_wa", columnList = "tenant_id,wa_user"),
        @Index(name = "idx_booking_tenant_slot", columnList = "tenant_id,status,slot_start"),
        @Index(name = "idx_booking_reminder", columnList = "status,slot_start")
})
@Getter
@Setter
public class BookingRequest {

    public static final String COLLECTING = "COLLECTING";
    public static final String SENT_TO_RECEPTIONIST = "SENT_TO_RECEPTIONIST";
    /** Bot reserved a free clinic slot (live booking confirm). */
    public static final String CONFIRMED = "CONFIRMED";
    public static final String COMPLETED = "COMPLETED";
    /** Team declined a waiting request. A later booking can open a new row. */
    public static final String REJECTED = "REJECTED";
    public static final String CANCELLED = "CANCELLED";
    /** Customer did not show; paid deposit is forfeited per policy. */
    public static final String NO_SHOW = "NO_SHOW";
    /** Waiting request whose time passed >1h ago; auto-expired, never shown waiting. */
    public static final String EXPIRED = "EXPIRED";
    /** Duplicate pending row merged into the kept request. Never shown as waiting. */
    public static final String SUPERSEDED = "SUPERSEDED";
    public static final String CUSTOMER_EXISTING = "existing";
    public static final String CUSTOMER_NEW = "new";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;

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

    /** Concrete reserved start when status is CONFIRMED (Asia/Kuala_Lumpur clinic clock). */
    @Column(name = "slot_start")
    private Instant slotStart;

    @Column(name = "visit_type", length = 16)
    private String visitType;

    /**
     * This company's questions and the customer's answers, as JSON.
     * Day, time, and phone stay in their own columns because the calendar uses them.
     */
    @Type(type = "text")
    @Column(name = "answers")
    private String answers;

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


    @Column(name = "slot_end")
    private Instant slotEnd;
    @Column(name = "service_id")
    private Long serviceId;
    @Column(name = "resource_id")
    private Long resourceId;
    /** Pending request holds its slot until this time; team confirm makes it permanent. */
    @Column(name = "hold_expires_at")
    private Instant holdExpiresAt;
    /** Sum of matched service durations. Null on old rows / unknown duration. */
    @Column(name = "duration_minutes")
    private Integer durationMinutes;
    /** CSV of matched service ids when multiple treatments were requested. */
    @Column(name = "service_ids", length = 255)
    private String serviceIds;
    /** Team manually booked over capacity/rest/Google busy. */
    @Column(name = "team_override")
    private Boolean teamOverride;
    @Column(name = "google_event_id", length = 255)
    private String googleEventId;
    @Column(name = "cancelled_at")
    private Instant cancelledAt;
    @Column(name = "expired_at")
    private Instant expiredAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "sent_at")
    private Instant sentAt;

    /** When this duplicate was merged into supersededById (audit only, no customer notice). */
    @Column(name = "superseded_at")
    private Instant supersededAt;

    @Column(name = "superseded_by_id")
    private Long supersededById;

    /** Set after the one pre-appointment reminder is accepted by the channel. */
    @Column(name = "reminded_at")
    private Instant remindedAt;

    // Explicit accessors (deploy compile failed to resolve the Lombok-generated
    // getPreferredTime in IntegrationService; do not rely on Lombok for these).
    public String getPreferredDate() { return preferredDate; }
    public void setPreferredDate(String preferredDate) { this.preferredDate = preferredDate; }
    public String getPreferredTime() { return preferredTime; }
    public void setPreferredTime(String preferredTime) { this.preferredTime = preferredTime; }

}
