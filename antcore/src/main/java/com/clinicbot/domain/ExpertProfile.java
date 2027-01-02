package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * A real person who signed up through the public expert portal (/expert).
 * Only APPROVED + email-verified experts are ever listed to tenants.
 * Contact, KYC and payout details are private: never in a public listing,
 * contact is revealed to a tenant only after that tenant paid a deposit,
 * and the payout account is stored encrypted and shown masked.
 * Sample rows (is_sample=true) are preview-only: labelled in UI, never hireable.
 */
@Entity
@Table(name = "expert_profile", indexes = {
        @Index(name = "idx_expert_status", columnList = "status,created_at")
})
@Getter
@Setter
public class ExpertProfile {

    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String INFO_REQUESTED = "INFO_REQUESTED";
    public static final String SUSPENDED = "SUSPENDED";

    public static final String KYC_NOT_SUBMITTED = "NOT_SUBMITTED";
    public static final String KYC_SUBMITTED = "SUBMITTED";
    public static final String KYC_VERIFIED = "VERIFIED";
    public static final String KYC_REJECTED = "REJECTED";

    public static final String AVAILABLE = "AVAILABLE";
    public static final String BUSY = "BUSY";
    public static final String UNAVAILABLE = "UNAVAILABLE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 128)
    private String displayName;

    @Column(length = 200)
    private String headline;

    @Type(type = "text")
    @Column
    private String bio;

    /** Comma-separated category ids (see MarketplaceService.CATEGORIES). */
    @Column(length = 500)
    private String categories;

    /** Comma-separated free-text skills. */
    @Type(type = "text")
    @Column
    private String skills;

    /** Comma-separated language codes: en, ms, zh, ta, other labels allowed. */
    @Column(length = 200)
    private String languages;

    @Column(length = 128)
    private String location;

    @Column(nullable = false)
    private boolean remote = true;

    /** HOURLY, FIXED or BOTH. Amounts in sen (MYR). */
    @Column(name = "rate_type", length = 16)
    private String rateType = "HOURLY";

    @Column(name = "hourly_rate_sen")
    private Long hourlyRateSen;

    @Column(name = "fixed_rate_sen")
    private Long fixedRateSen;

    /** One portfolio URL per line. */
    @Type(type = "text")
    @Column(name = "portfolio_urls")
    private String portfolioUrls;

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    /** Owner-provided public LinkedIn profile. Nullable for old rows/samples. */
    @Column(name = "linkedin_url", length = 500)
    private String linkedinUrl;

    /** Private resume file in platform storage. Never public; owner/admin/
     *  hiring business after deposit only. Nullable for old rows. */
    @Column(name = "resume_storage_key", length = 500)
    private String resumeStorageKey;

    @Column(name = "resume_filename", length = 255)
    private String resumeFilename;

    @Column(name = "resume_content_type", length = 128)
    private String resumeContentType;

    @Column(name = "resume_size")
    private Long resumeSize;

    @Column(name = "resume_uploaded_at")
    private Instant resumeUploadedAt;

    /** Private contact. Revealed to a tenant only after deposit paid. */
    @Column(length = 32)
    private String phone;

    @Column(length = 32)
    private String whatsapp;

    @Column(nullable = false, length = 16)
    private String availability = AVAILABLE;

    @Column(name = "availability_note", length = 200)
    private String availabilityNote;

    /** e.g. MYKAD, PASSPORT, SSM, OTHER. The document itself is never stored here. */
    @Column(name = "kyc_doc_type", length = 32)
    private String kycDocType;

    /** Masked reference / secure link the admin checks. Never shown to tenants. */
    @Column(name = "kyc_doc_ref", length = 500)
    private String kycDocRef;

    @Column(name = "kyc_status", nullable = false, length = 16)
    private String kycStatus = KYC_NOT_SUBMITTED;

    @Column(name = "payout_bank", length = 128)
    private String payoutBank;

    @Column(name = "payout_name", length = 128)
    private String payoutName;

    /** AES-GCM encrypted via ModelKeyCrypto. Never returned in plaintext except
     *  the audited superuser payout-reveal endpoint. */
    @Type(type = "text")
    @Column(name = "payout_account_enc")
    private String payoutAccountEnc;

    @Column(nullable = false, length = 16)
    private String status = PENDING;

    @Type(type = "text")
    @Column(name = "admin_note")
    private String adminNote;

    @Column(name = "is_sample", nullable = false, columnDefinition = "boolean not null default false")
    private boolean sample = false;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified = false;

    /** SHA-256 of the email verification token. Blank when none is waiting. */
    @Column(name = "verify_token_hash", unique = true, length = 64)
    private String verifyTokenHash;

    @Column(name = "verify_expires")
    private Instant verifyExpires;

    @Column(name = "session_token", unique = true, length = 64)
    private String sessionToken;

    @Column(name = "session_seen_at")
    private Instant sessionSeenAt;

    /** Rating aggregate from real confirmed-job reviews only. */
    @Column(name = "rating_sum", nullable = false)
    private int ratingSum = 0;

    @Column(name = "rating_count", nullable = false)
    private int ratingCount = 0;

    @Column(name = "completed_jobs", nullable = false)
    private int completedJobs = 0;

    @Column(name = "terms_accepted_at")
    private Instant termsAcceptedAt;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "approved_by", length = 160)
    private String approvedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
