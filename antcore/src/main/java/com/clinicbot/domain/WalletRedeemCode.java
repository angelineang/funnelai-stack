package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.Instant;

/**
 * Short manual code a customer can read out when staff cannot scan the QR.
 * Only the keyed hash is stored; the code is single-use for redeem and
 * expires. Staff must be signed in to the portal to use it.
 */
@Entity
@Table(name = "wallet_redeem_code")
@Getter
@Setter
public class WalletRedeemCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "wa_user", nullable = false, length = 64)
    private String waUser;

    @Column(name = "program_id", nullable = false, length = 32)
    private String programId;

    @Column(name = "card_id")
    private Long cardId;

    @Column(name = "code_hash", nullable = false, unique = true, length = 128)
    private String codeHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
