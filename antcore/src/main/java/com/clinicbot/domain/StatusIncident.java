package com.clinicbot.domain;
import lombok.Getter; import lombok.Setter;
import javax.persistence.*; import java.time.Instant;
/** Public status-page incident, managed by a superuser. Never contains tenant data. */
@Entity @Table(name="status_incident")
@Getter @Setter
public class StatusIncident {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(nullable=false,length=200) private String title;
    @Column(columnDefinition="text") private String body;
    /** api|database|redis|meta|stripe|all */
    @Column(nullable=false,length=24) private String component="all";
    /** investigating|identified|monitoring|resolved */
    @Column(nullable=false,length=24) private String status="investigating";
    /** minor|major|critical */
    @Column(nullable=false,length=16) private String severity="minor";
    @Column(name="started_at",nullable=false) private Instant startedAt=Instant.now();
    @Column(name="resolved_at") private Instant resolvedAt;
    @Column(name="created_by",length=160) private String createdBy;
    @Column(name="created_at",nullable=false) private Instant createdAt=Instant.now();
    @Column(name="updated_at",nullable=false) private Instant updatedAt=Instant.now();
}
