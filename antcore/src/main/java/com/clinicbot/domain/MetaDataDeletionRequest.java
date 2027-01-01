package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Index;
import javax.persistence.Table;
import java.time.Instant;

/**
 * One Meta data-deletion callback request (signed_request verified).
 * Old-DB safe: new table created by Hibernate ddl-auto=update.
 * meta_user_id is kept only so staff can complete manual follow-up when the
 * app-scoped id does not match a stored Messenger/Instagram channel id;
 * it is never shown on the public status page.
 */
@Entity
@Table(name = "meta_data_deletion_request",
        indexes = {@Index(name = "idx_meta_deletion_code", columnList = "confirmation_code", unique = true)})
@Getter
@Setter
public class MetaDataDeletionRequest {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_PENDING_MANUAL = "PENDING_MANUAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "confirmation_code", nullable = false, unique = true, length = 64)
    private String confirmationCode;

    @Column(name = "meta_user_id", nullable = false, length = 128)
    private String metaUserId;

    @Column(nullable = false, length = 32)
    private String status = STATUS_PENDING;

    @Column(name = "matched_leads", nullable = false)
    private int matchedLeads = 0;

    @Column(length = 500)
    private String detail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "completed_at")
    private Instant completedAt;
}
