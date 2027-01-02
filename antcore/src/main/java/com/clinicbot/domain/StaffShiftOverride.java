package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*;
import java.time.LocalDate;
/** One-date roster shift / leave override for a staff member or room. */
@Entity @Table(name="staff_shift_override", indexes=@Index(name="idx_sso_tenant_date", columnList="tenant_id,shift_date"))
@Getter @Setter
public class StaffShiftOverride {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="tenant_id", nullable=false) private Long tenantId;
 @Column(name="resource_id", nullable=false) private Long resourceId;
 @Column(name="branch_id") private Long branchId;
 @Column(name="shift_date", nullable=false) private LocalDate shiftDate;
 @Column(name="open_time", length=5) private String openTime;
 @Column(name="close_time", length=5) private String closeTime;
 @Column(name="break_start_time", length=5) private String breakStartTime;
 @Column(name="break_end_time", length=5) private String breakEndTime;
 /** True = leave/off that date, regardless of weekly roster. */
 @Column(nullable=false) private boolean closed=false;
 @Column(length=255) private String note;
}
