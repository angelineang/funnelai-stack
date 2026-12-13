package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "video_job")
@Getter
@Setter
public class VideoJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 255)
    private String title;

    @Type(type = "text")
    @Column(nullable = false)
    private String prompt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private VideoJobStatus status = VideoJobStatus.NOT_CONNECTED;

    @Column(name = "provider", length = 32)
    private String provider;

    @Column(name = "provider_task_id", length = 64)
    private String providerTaskId;

    @Type(type = "text")
    @Column(name = "output_url")
    private String outputUrl;

    @Type(type = "text")
    @Column(name = "failure_message")
    private String failureMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

}
