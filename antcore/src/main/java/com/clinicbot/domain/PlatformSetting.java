package com.clinicbot.domain;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.domain.Persistable;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.PostLoad;
import javax.persistence.PostPersist;
import javax.persistence.Table;
import javax.persistence.Transient;

/** One row for the whole platform. Login kick-out lives here, not in application config. */
@Entity
@Table(name = "platform_setting")
@Getter
@Setter
public class PlatformSetting implements Persistable<Long> {

    public static final long ROW_ID = 1L;

    @Id
    private Long id = Long.valueOf(ROW_ID);

    @Column(name = "idle_minutes", nullable = false)
    private int idleMinutes = 10;

    @Transient
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private boolean isNew = true;

    /** JSON blob for routing rule preference overrides. Null means use code defaults. */
    @Column(name = "routing_rule_prefs", columnDefinition = "TEXT")
    private String routingRulePrefs;

    /** JSON blob for per-industry model preference overrides. Null means use code defaults. */
    @Column(name = "routing_industry_prefs", columnDefinition = "TEXT")
    private String routingIndustryPrefs;

    /** JSON array of stage names. Null means Photo, Chinese, then Industry. */
    @Column(name = "routing_stage_order", columnDefinition = "TEXT")
    private String routingStageOrder;

    /**
     * JSON map of provider id → model id for platform keys
     * (e.g. {"claude":"claude-haiku-4-5","openai":"gpt-4o-mini"}).
     * Null / missing key means use the env / application.yml default.
     */
    @Column(name = "llm_models", columnDefinition = "TEXT")
    private String llmModels;

    /**
     * JSON map of video engine id → Runway Dev model id
     * (e.g. {"kling":"kling_4","seedance":"seedance2_5"}).
     * Null / missing key means use the code default for that engine.
     */
    @Column(name = "video_models", columnDefinition = "TEXT")
    private String videoModels;

    /**
     * JSON map of voice engine id → Runway Dev speech model id
     * (e.g. {"eleven":"eleven_v4","seed-audio":"seed_audio"}).
     */
    @Column(name = "voice_models", columnDefinition = "TEXT")
    private String voiceModels;

    /**
     * JSON map of Stripe MYR price ids auto-created/found by StripePriceSyncService
     * ({"sprout_monthly":"price_...","sprout_yearly":...,"grove_monthly":...,"grove_yearly":...}).
     * Env STRIPE_PRICE_*_MYR overrides these. Price ids are not secret.
     */
    @Column(name = "stripe_myr_prices", columnDefinition = "TEXT")
    private String stripeMyrPrices;

    /**
     * Auto-generated VAPID public key (base64url P-256 point). Public by
     * design — browsers need it to subscribe. Null when env keys are used
     * or push has never been initialised.
     */
    @Column(name = "vapid_public_key", length = 128)
    private String vapidPublicKey;

    /**
     * Auto-generated VAPID private scalar, AES-256-GCM encrypted via
     * ModelKeyCrypto (enc:v0/v1:...). Never stored or returned in plaintext.
     */
    @Column(name = "vapid_private_key_enc", columnDefinition = "TEXT")
    private String vapidPrivateKeyEnc;

    @Column(name = "vapid_created_at")
    private java.time.Instant vapidCreatedAt;

    /**
     * Human Marketplace config JSON: {"commissionPercent":15,"depositPercent":50}.
     * Null means code defaults (15% commission, 50% deposit).
     */
    @Column(name = "marketplace_config", columnDefinition = "TEXT")
    private String marketplaceConfig;

    /**
     * Apple/Google Wallet setup saved from the admin page: one JSON object of
     * field -> value, AES-256-GCM encrypted via ModelKeyCrypto as a whole.
     * Env values always win over these and are never copied here.
     */
    @Column(name = "wallet_config_enc", columnDefinition = "TEXT")
    private String walletConfigEnc;

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    private void saved() {
        this.isNew = false;
    }
}
