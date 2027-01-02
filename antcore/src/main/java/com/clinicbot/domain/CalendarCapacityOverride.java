package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*;
import java.time.LocalDate;
/** One-date capacity override, optionally scoped to a branch and/or service. */
@Entity @Table(name="calendar_capacity_override", indexes=@Index(name="idx_cco_tenant_date", columnList="tenant_id,override_date"))
@Getter @Setter
public class CalendarCapacityOverride {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="tenant_id", nullable=false) private Long tenantId;
 @Column(name="branch_id") private Long branchId;
 @Column(name="service_id") private Long serviceId;
 @Column(name="override_date", nullable=false) private LocalDate overrideDate;
 @Column(nullable=false) private int capacity;
 @Column(length=255) private String note;
}
