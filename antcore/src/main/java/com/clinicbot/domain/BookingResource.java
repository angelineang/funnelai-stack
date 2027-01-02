package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*;
/** Staff member or room that can take bookings. */
@Entity @Table(name="booking_resource", indexes=@Index(name="idx_bres_tenant", columnList="tenant_id"))
@Getter @Setter
public class BookingResource {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="tenant_id", nullable=false) private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;
 @Column(nullable=false, length=160) private String name;
 @Column(length=32) private String kind="staff";
 @Column(nullable=false) private boolean active=true;
 /** CSV service ids this staff/room can handle. Null/empty = all services. */
 @Column(name="service_ids", length=500) private String serviceIds;
}
