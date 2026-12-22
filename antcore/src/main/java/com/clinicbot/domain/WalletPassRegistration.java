package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * One issued wallet pass for one stamp card. Apple rows gain a device +
 * push token when the phone registers for updates (PassKit web service);
 * Google rows track the loyalty object id for REST balance updates.
 * The pass authentication token itself is never stored, only its hash.
 */
@Entity
@Table(name = "wallet_pass_registration", uniqueConstraints = @UniqueConstraint(
        name = "uk_wallet_pass_serial_device",
        columnNames = {"serial_number", "device_library_identifier"}))
@Getter
@Setter
public class WalletPassRegistration {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "wa_user", nullable = false, length = 64)
    private String waUser;

    /** Base program id (no ~cycle suffix). */
    @Column(name = "program_id", nullable = false, length = 32)
    private String programId;

    @Column(name = "card_id")
    private Long cardId;

    /** apple or google. */
    @Column(nullable = false, length = 16)
    private String platform;

    @Column(name = "serial_number", nullable = false, length = 128)
    private String serialNumber;

    @Column(name = "pass_type_id", length = 128)
    private String passTypeId;

    /** Apple deviceLibraryIdentifier; empty until the phone registers. */
    @Column(name = "device_library_identifier", nullable = false, length = 128)
    private String deviceLibraryIdentifier = "";

    @Column(name = "push_token", length = 512)
    private String pushToken;

    @Column(name = "auth_token_hash", length = 128)
    private String authTokenHash;

    @Column(name = "google_object_id", length = 255)
    private String googleObjectId;

    @Column(name = "last_stamps", nullable = false)
    private int lastStamps;

    @Column(name = "last_status", length = 16)
    private String lastStatus;

    @Column(name = "last_sync_at")
    private Instant lastSyncAt;

    @Column(name = "last_sync_error", length = 500)
    private String lastSyncError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
