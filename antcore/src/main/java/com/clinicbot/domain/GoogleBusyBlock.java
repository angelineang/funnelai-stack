package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*; import java.time.Instant;
/** Busy interval pulled from Google Calendar freebusy; blocks slot availability. */
@Entity @Table(name="google_busy_block", indexes=@Index(name="idx_gbusy_tenant", columnList="tenant_id,start_at"))
@Getter @Setter
public class GoogleBusyBlock {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="tenant_id", nullable=false) private Long tenantId;
 @Column(name="start_at", nullable=false) private Instant startAt;
 @Column(name="end_at", nullable=false) private Instant endAt;
}
