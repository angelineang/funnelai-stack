package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*; import java.time.Instant;
/** Blocked period (holiday, maintenance). resourceId null = everyone. */
@Entity @Table(name="calendar_blackout", indexes=@Index(name="idx_blackout_tenant", columnList="tenant_id,start_at"))
@Getter @Setter
public class CalendarBlackout {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="tenant_id", nullable=false) private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;
 @Column(name="resource_id") private Long resourceId;
 @Column(name="start_at", nullable=false) private Instant startAt;
 @Column(name="end_at", nullable=false) private Instant endAt;
 @Column(length=255) private String reason;
}
