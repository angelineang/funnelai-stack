package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*;
/** Bookable service with duration/buffer for the internal calendar. */
@Entity @Table(name="booking_service", indexes=@Index(name="idx_bsvc_tenant", columnList="tenant_id"))
@Getter @Setter
public class BookingServiceItem {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="tenant_id", nullable=false) private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;
 @Column(nullable=false, length=160) private String name;
 @Column(name="duration_minutes", nullable=false) private int durationMinutes=60;
 @Column(name="buffer_minutes", nullable=false) private int bufferMinutes=0;
 @Column(nullable=false) private boolean active=true;
 /** Service price in sen; a %-of-price deposit rule computes from this. Null = not priced. */
 @Column(name="price_sen") private Long priceSen;
 /** Max concurrent bookings for this service. Null = branch/weekday/tenant/roster capacity. */
 @Column(name="capacity_per_slot") private Integer capacityPerSlot;
}
