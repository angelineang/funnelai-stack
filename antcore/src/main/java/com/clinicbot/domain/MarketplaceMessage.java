package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/** Job thread message. deliverable=true marks a delivery submission. */
@Entity
@Table(name = "marketplace_message", indexes = {
        @Index(name = "idx_mkt_msg_job", columnList = "job_id,created_at")
})
@Getter
@Setter
public class MarketplaceMessage {

    public static final String TENANT = "TENANT";
    public static final String EXPERT = "EXPERT";
    public static final String ADMIN = "ADMIN";
    public static final String SYSTEM = "SYSTEM";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Column(name = "sender_type", nullable = false, length = 16)
    private String senderType;

    @Column(name = "sender_label", length = 160)
    private String senderLabel;

    @Type(type = "text")
    @Column(nullable = false)
    private String body;

    @Column(nullable = false)
    private boolean deliverable = false;

    @Column(name = "attachment_url", length = 500)
    private String attachmentUrl;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
