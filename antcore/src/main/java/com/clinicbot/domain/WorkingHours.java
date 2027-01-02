package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*;
/** Weekly working hours. resourceId null = whole business. Times "HH:mm" Asia/Kuala_Lumpur. */
@Entity @Table(name="working_hours", indexes=@Index(name="idx_wh_tenant", columnList="tenant_id"))
@Getter @Setter
public class WorkingHours {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="tenant_id", nullable=false) private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;
 @Column(name="resource_id") private Long resourceId;
 @Column(name="day_of_week", nullable=false) private int dayOfWeek; // 1 Mon .. 7 Sun
 @Column(name="open_time", length=5) private String openTime="10:00";
 @Column(name="close_time", length=5) private String closeTime="18:00";
 // Optional daily rest/break interval "HH:mm"; both null = no break (old rows migrate as null).
 @Column(name="break_start_time", length=5) private String breakStartTime;
 @Column(name="break_end_time", length=5) private String breakEndTime;
 @Column(nullable=false) private boolean closed=false;
 /** Weekday capacity for business rows. Null = tenant/roster capacity. */
 @Column(name="capacity_per_slot") private Integer capacityPerSlot;
}
