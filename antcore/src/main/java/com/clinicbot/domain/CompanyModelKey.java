package com.clinicbot.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;

/**
 * One model account key for one company.
 * apiKey is AES-256-GCM ciphertext (see ModelKeyCrypto); legacy plaintext rows are
 * encrypted in place on startup. Never written to logs or API responses.
 */
@Entity
@Table(name = "company_model_key", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"tenant_id", "provider"})
})
@Getter
@Setter
public class CompanyModelKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 32)
    private String provider;

    /** Company model key. Do not log this value. */
    @Getter(onMethod_ = {@JsonIgnore})
    @Setter(onMethod_ = {@JsonIgnore})
    @Type(type = "text")
    @Column(name = "api_key", nullable = false)
    private String apiKey;

    /**
     * Optional provider model id for this company's key
     * (e.g. claude-haiku-4-5). Blank means platform / env default.
     */
    @Column(name = "model", length = 128)
    private String model;

    /** Last 4 chars of the key, for masked display without decrypting. */
    @Column(name = "key_last4", length = 8)
    private String keyLast4;

    /** VALID, INVALID, QUOTA, or UNTESTED. Null on legacy rows means UNTESTED. */
    @Column(name = "key_status", length = 16)
    private String keyStatus;

    @Column(name = "key_last_tested_at")
    private java.time.Instant keyLastTestedAt;

    /** Sanitised last test/runtime error. Never contains key material. */
    @Column(name = "key_last_error", length = 255)
    private String keyLastError;
}
