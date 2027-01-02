package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import lombok.AccessLevel;
import com.clinicbot.util.TimeoutPolicy;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "tenant")
@Getter
@Setter
public class Tenant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private boolean active = true;

    /** Hidden from user config after delete. Null means the company is still listed. */
    @Column(name = "removed")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean removed;

    /** Clinic WhatsApp business number / Meta phone number id mapping key */
    @Column(name = "whatsapp_from", nullable = false, unique = true, length = 64)
    private String whatsappFrom;

    @Column(name = "meta_phone_number_id", length = 64)
    private String metaPhoneNumberId;

    /** WhatsApp Business Account id, needed to sync/create message templates. */
    @Column(name = "meta_waba_id", length = 64)
    private String metaWabaId;

    /** This company's own WhatsApp access token, AES-256-GCM encrypted, never returned. */
    @Type(type = "text")
    @Column(name = "meta_access_token_enc")
    private String metaAccessTokenEnc;
    @Column(name = "meta_display_phone", length = 32)
    private String metaDisplayPhone;
    @Column(name = "meta_verified_name", length = 128)
    private String metaVerifiedName;
    /** manual or embedded_signup. */
    @Column(name = "meta_waba_source", length = 24)
    private String metaWabaSource;
    @Column(name = "meta_webhook_subscribed_at")
    private java.time.Instant metaWebhookSubscribedAt;
    @Column(name = "meta_templates_synced_at")
    private java.time.Instant metaTemplatesSyncedAt;
    /** Last WhatsApp sync/activity stamp for Dashboard (webhook, template sync, connect). Null on old rows. */
    @Column(name = "whatsapp_last_sync_at")
    private java.time.Instant whatsappLastSyncAt;
    @Column(name = "meta_templates_count")
    private Integer metaTemplatesCount;
    @Column(name = "meta_test_sent_at")
    private java.time.Instant metaTestSentAt;
    @Column(name = "meta_last_error", length = 500)
    private String metaLastError;
    /** Two-step registration PIN from Embedded Signup, AES-256-GCM encrypted, never returned. */
    @Type(type = "text")
    @Column(name = "meta_register_pin_enc")
    private String metaRegisterPinEnc;

    /** Coexistence: number also lives in WhatsApp Business app (is_on_biz_app). */
    @Column(name = "meta_coexistence")
    private Boolean metaCoexistence;
    @Column(name = "meta_coexistence_at")
    private java.time.Instant metaCoexistenceAt;
    /** When contacts/history smb_app_data sync was requested (24h window). */
    @Column(name = "meta_smb_sync_requested_at")
    private java.time.Instant metaSmbSyncRequestedAt;

    @Column(name = "voice_transcription_enabled")
    private Boolean voiceTranscriptionEnabled;
    @Column(name = "bot_voice_enabled")
    private Boolean botVoiceEnabled;
    @Column(name = "bot_voice_text_fallback")
    private Boolean botVoiceTextFallback;
    @Column(name = "bot_voice_language", length = 24)
    private String botVoiceLanguage;

    @Column(nullable = false, length = 16)
    private String locale = "en";

    @Type(type = "text")
    @Column(name = "persona_prompt", nullable = false)
    private String personaPrompt;

    @Column(name = "emotion_enabled", nullable = false)
    private boolean emotionEnabled = true;

    /** Stamp card title. Null means "Stamp card". */
    @Column(name = "loyalty_card_name", length = 64)
    private String loyaltyCardName;

    /** Stamps required for the reward. Null means 10. */
    @Column(name = "loyalty_goal")
    private Integer loyaltyGoal;

    /** What a full card is worth. Null means a reward chosen by the clinic. */
    @Column(name = "loyalty_reward", length = 160)
    private String loyaltyReward;

    /** Wallet company toggles (Wallet tab, company admin). Null = send/push on, nearby off. */
    @Column(name = "wallet_send_enabled")
    private Boolean walletSendEnabled;
    @Column(name = "wallet_push_enabled")
    private Boolean walletPushEnabled;
    @Column(name = "wallet_nearby_enabled")
    private Boolean walletNearbyEnabled;
    @Column(name = "wallet_nearby_text", length = 128)
    private String walletNearbyText;
    @Column(name = "wallet_nearby_lat")
    private Double walletNearbyLat;
    @Column(name = "wallet_nearby_lng")
    private Double walletNearbyLng;
    /** Pass background: navy, emerald, rose or charcoal. Null = navy. */
    @Column(name = "wallet_card_color", length = 16)
    private String walletCardColor;

    /** JSON list of stamp collections. Empty means the single card above. */
    @Type(type = "text")
    @Column(name = "loyalty_programs")
    private String loyaltyPrograms;

    @Enumerated(EnumType.STRING)
    @Column(name = "llm_mode", nullable = false, length = 16)
    private LlmMode llmMode = LlmMode.PLATFORM;

    /**
     * True once llmMode was set explicitly (mode switch, new tenant, or the one-time
     * startup migration). Guards the migration so switching back to Smart Routing
     * with keys kept is never flipped to BYOK on restart.
     */
    @Column(name = "llm_mode_explicit", nullable = false, columnDefinition = "boolean not null default false")
    private boolean llmModeExplicit;

    /** BYOK per-task routing preference JSON: {"PHOTO":"gemini","CHINESE":"qwen",...}. */
    @Type(type = "text")
    @Column(name = "routing_prefs")
    private String routingPrefs;

    @Column(name = "llm_model", length = 64)
    private String llmModel;

    @Column(name = "token_quota_month", nullable = false)
    private int tokenQuotaMonth = 500000;

    @Column(name = "kb_index", nullable = false, length = 128)
    private String kbIndex;

    @Column(name = "qa_index", nullable = false, length = 128)
    private String qaIndex;

    @Enumerated(EnumType.STRING)
    @Column(name = "subscription_plan", nullable = false, length = 16)
    private SubscriptionPlan subscriptionPlan = SubscriptionPlan.TRIAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "subscription_status", nullable = false, length = 16)
    private SubscriptionStatus subscriptionStatus = SubscriptionStatus.TRIALING;

    @Column(name = "stripe_customer_id", length = 128)
    private String stripeCustomerId;

    @Column(name = "stripe_subscription_id", length = 128)
    private String stripeSubscriptionId;

    @Column(name = "subscription_ends_at")
    private Instant subscriptionEndsAt;

    /** Scheduled downgrade target colony (free/sprout/grove/canopy); null when none pending. */
    @Column(name = "pending_colony", length = 16)
    private String pendingColony;

    /** When the pending downgrade takes effect (end of the current paid cycle). */
    @Column(name = "pending_plan_effective_at")
    private Instant pendingPlanEffectiveAt;

    /** Billing currency of the current paid cycle: MYR for new plans, USD for grandfathered legacy subscribers. Null = legacy (USD if a Stripe subscription exists, else MYR). */
    @Column(name = "billing_currency", length = 8)
    private String billingCurrency;

    /** Billing interval of the current paid cycle: month or year. Null = month. */
    @Column(name = "billing_interval", length = 8)
    private String billingInterval;

    /** Interval for the pending plan switch (month/year); null when none pending. */
    @Column(name = "pending_interval", length = 8)
    private String pendingInterval;

    /** Stripe subscription schedule id for the pending downgrade, when Stripe accepted one. */
    @Column(name = "stripe_schedule_id", length = 128)
    private String stripeScheduleId;

    /** Cancel scheduled: access continues until subscriptionEndsAt, then CANCELED. */
    @Column(name = "subscription_cancel_at_period_end", columnDefinition = "boolean not null default false")
    private boolean subscriptionCancelAtPeriodEnd;

    @Column(name = "subscription_cancelled_at")
    private Instant subscriptionCancelledAt;

    /** REGULAR is 10 stored items, PREMIUM is 20, VIP is unlimited. */
    @Column(name = "knowledge_plan", length = 16)
    @Getter(AccessLevel.NONE)
    private String knowledgePlan;

    /** Colony size: sprout, grove, or canopy. */
    @Column(name = "colony", length = 16)
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private String colony;

    @Column(name = "billing_email", length = 255)
    private String billingEmail;

    /** JSON map of stack role to engine id. Empty means the platform default. */
    @Type(type = "text")
    @Column(name = "engine_stack")
    private String engineStack;

    /** Industry template id. Null means the loaded Beauty and wellness demo. */
    @Column(name = "industry_template", length = 32)
    @Getter(AccessLevel.NONE)
    private String industryTemplate;

    /**
     * Business type (P1d catalog): SERVICE, RETAIL or HYBRID. Null on rows
     * created before this column means the owner has not chosen yet — the
     * bot keeps its previous behaviour and only a suggestion is shown.
     * Owner/admin controlled; auto-detect never writes this column.
     */
    @Column(name = "business_type", length = 16)
    private String businessType;

    @Column(name = "business_type_set_by", length = 128)
    private String businessTypeSetBy;

    @Column(name = "business_type_set_at")
    private Instant businessTypeSetAt;

    /** Flat delivery fee in sen for retail carts. Null = no delivery fee charged. */
    @Column(name = "catalog_delivery_fee_sen")
    private Long catalogDeliveryFeeSen;

    /** Hours an open cart may sit idle before the abandoned-recovery hook fires. Null = 4. */
    @Column(name = "catalog_cart_recovery_hours")
    private Integer catalogCartRecoveryHours;

    /** JSON array of staff strategy prompts for this company. */
    @Type(type = "text")
    @Column(name = "funnel_strategies")
    private String funnelStrategies;

    /** Null on rows created before these columns means the skill default (qualify and book on). */
    @Column(name = "skill_qualify")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean skillQualify = Boolean.TRUE;

    @Column(name = "skill_book")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean skillBook = Boolean.TRUE;

    @Column(name = "skill_follow_up")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean skillFollowUp = Boolean.FALSE;

    @Column(name = "skill_handoff")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean skillHandoff = Boolean.FALSE;

    /** Which stored follow-ups would be spoken. A call is not placed from these flags. */
    @Column(name = "voice_cold")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean voiceCold = Boolean.FALSE;

    @Column(name = "voice_post_treatment")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean voicePostTreatment = Boolean.FALSE;

    @Column(name = "voice_win_back")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean voiceWinBack = Boolean.FALSE;

    /**
     * Brand-voice chip: en, ms, zh, manglish, or yue.
     * Null means the chip follows {@link #locale}. Optional so existing rows still start.
     */
    @Column(name = "brand_voice", length = 32)
    private String brandVoice;

    /** Product and service answers. Null on older rows means on. */
    @Column(name = "skill_faq")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean skillFaq = Boolean.TRUE;

    /** Preference only. Null on older rows means on. This flag does not charge a card. */
    @Column(name = "skill_payment")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean skillPayment = Boolean.TRUE;

    /** WhatsApp number that receives booking requests and handover alerts. Empty means dashboard only. */
    @Column(name = "receptionist_whatsapp", length = 32)
    private String receptionistWhatsapp;

    /**
     * When true, antcore pulls Facebook Page comments and posts AI replies.
     * Null / false means sync is manual only and auto-reply is off.
     */
    @Column(name = "social_comment_auto_reply")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean socialCommentAutoReply = Boolean.FALSE;

    /**
     * When true, antcore schedules an AI Facebook post on enabled weekdays.
     * Null / false means the weekly auto-post calendar is off.
     */
    @Column(name = "social_auto_post")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean socialAutoPost = Boolean.FALSE;

    /** ISO weekdays 1=Mon … 7=Sun, comma-separated. Null means all seven days. */
    @Column(name = "social_auto_post_days", length = 32)
    private String socialAutoPostDays;

    /** Local hour (0–23) to schedule the daily auto-post. Null means 9. */
    @Column(name = "social_auto_post_hour")
    private Integer socialAutoPostHour;

    /** Local minute (0–59) to schedule the daily auto-post. Null means 0. */
    @Column(name = "social_auto_post_minute")
    private Integer socialAutoPostMinute;

    /** Team-inbox first-response SLA target in minutes. Null means 15. */
    @Column(name = "inbox_sla_minutes")
    private Integer inboxSlaMinutes;

    /** Owner's content direction for AI auto-posts (topics, tone, language). */
    @Column(name = "social_auto_post_content", columnDefinition = "text")
    private String socialAutoPostContent;

    /**
     * When true (default), a complete booking request reserves a free clinic slot and
     * is marked CONFIRMED. Null means on. Set false to keep receptionist-only confirm.
     */
    @Column(name = "booking_auto_confirm")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean bookingAutoConfirm = Boolean.TRUE;

    /** JSON list of intake questions. Null means the Nuvo default list. */
    @Column(name = "intake_questions", columnDefinition = "text")
    private String intakeQuestions;

    /** JSON list of handover rules. Null means the built-in rules. */
    @Column(name = "handover_rules", columnDefinition = "text")
    private String handoverRules;

    /** JSON list of CRM tags. Null means the default list. "[]" means every tag was deleted. */
    @Column(name = "crm_tag_list", columnDefinition = "text")
    private String crmTagList;

    /**
     * Minutes a customer stays with the same agent.
     * Null on rows created before this column means 5 minutes.
     */
    @Column(name = "chat_session_minutes")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Integer chatSessionMinutes;

    /**
     * Minutes with no portal use before this company's sign-in is cleared.
     * Null on rows created before this column means 10 minutes.
     */
    @Column(name = "idle_minutes")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Integer idleMinutes;

    /** Sidebar mark for this company. Empty until they upload a PNG, JPG, WEBP, or GIF. */
    @Column(name = "logo_mime", length = 64)
    private String logoMime;

    @Type(type = "text")
    @Column(name = "logo_base64")
    private String logoBase64;

    @Type(type = "text")
    @Column(name = "google_access_token")
    private String googleAccessToken;

    @Type(type = "text")
    @Column(name = "google_refresh_token")
    private String googleRefreshToken;

    @Column(name = "google_token_expiry")
    private Instant googleTokenExpiry;
    /** Google account behind the legacy Google connection (display only, from userinfo at connect). */
    @Column(name = "google_email", length = 255)
    private String googleEmail;
    @Column(name = "google_name", length = 255)
    private String googleName;
    /** Scopes granted to the unified Google connection (space-separated). */
    @Type(type = "text") @Column(name = "google_scopes")
    private String googleScopes;
    /** Features disabled in the Google hub: csv of calendar,gsc,gbp. */
    @Column(name = "google_disabled_features", length = 255)
    private String googleDisabledFeatures;


    /** Internal booking calendar on/off. Bot offers real slots only when true. */
    @Column(name = "calendar_enabled")
    private Boolean calendarEnabled;
    @Column(name = "calendar_slot_minutes")
    private Integer calendarSlotMinutes;
    @Column(name = "calendar_buffer_minutes")
    private Integer calendarBufferMinutes;
    @Column(name = "calendar_reminder_hours")
    private Integer calendarReminderHours;
    @Column(name = "calendar_hold_hours")
    private Integer calendarHoldHours;
    /** Default customers per slot. Null = staff roster count, else 1. */
    @Column(name = "calendar_capacity_per_slot")
    private Integer calendarCapacityPerSlot;
    /** AUTO_BOOK_IF_AVAILABLE or TEAM_CONFIRM_FIRST. Null follows booking_auto_confirm. */
    @Column(name = "booking_flow_mode", length = 32)
    private String bookingFlowMode;
    /** Google Calendar OAuth tokens, AES-256-GCM encrypted (ModelKeyCrypto). */
    @Type(type = "text") @Column(name = "gcal_access_token")
    private String gcalAccessToken;
    @Type(type = "text") @Column(name = "gcal_refresh_token")
    private String gcalRefreshToken;
    @Column(name = "gcal_token_expiry")
    private Instant gcalTokenExpiry;
    @Column(name = "gcal_calendar_id", length = 255)
    private String gcalCalendarId;
    @Column(name = "gcal_email", length = 255)
    private String gcalEmail;
    @Column(name = "gcal_name", length = 255)
    private String gcalName;
    @Column(name = "gcal_last_sync_at")
    private Instant gcalLastSyncAt;
    @Column(name = "gcal_sync_error", length = 500)
    private String gcalSyncError;

    /** Google Search Console OAuth tokens, AES-256-GCM encrypted (ModelKeyCrypto). */
    @Type(type = "text") @Column(name = "gsc_access_token")
    private String gscAccessToken;
    @Type(type = "text") @Column(name = "gsc_refresh_token")
    private String gscRefreshToken;
    @Column(name = "gsc_token_expiry")
    private Instant gscTokenExpiry;
    /** Chosen Search Console property, e.g. https://example.com/ or sc-domain:example.com. */
    @Column(name = "gsc_property", length = 512)
    private String gscProperty;
    /** Google account behind the Search Console connection (display only, from userinfo at connect). */
    @Column(name = "gsc_email", length = 255)
    private String gscEmail;
    @Column(name = "gsc_name", length = 255)
    private String gscName;
    @Column(name = "gsc_last_sync_at")
    private Instant gscLastSyncAt;
    @Column(name = "gsc_sync_error", length = 500)
    private String gscSyncError;
    /** Cached Search Console snapshot JSON (performance/queries/pages/sitemaps). */
    @Type(type = "text") @Column(name = "gsc_cache_json")
    private String gscCacheJson;

    /** Google Business Profile OAuth tokens, AES-256-GCM encrypted (ModelKeyCrypto). */
    @Type(type = "text") @Column(name = "gbp_access_token")
    private String gbpAccessToken;
    @Type(type = "text") @Column(name = "gbp_refresh_token")
    private String gbpRefreshToken;
    @Column(name = "gbp_token_expiry")
    private Instant gbpTokenExpiry;
    /** Chosen Business Profile account (accounts/{id}) and location (locations/{id}). */
    @Column(name = "gbp_account", length = 255)
    private String gbpAccount;
    @Column(name = "gbp_location", length = 255)
    private String gbpLocation;
    @Column(name = "gbp_location_title", length = 255)
    private String gbpLocationTitle;
    /** Google account behind the Business Profile connection (display only, from userinfo at connect). */
    @Column(name = "gbp_email", length = 255)
    private String gbpEmail;
    @Column(name = "gbp_name", length = 255)
    private String gbpName;
    @Column(name = "gbp_last_sync_at")
    private Instant gbpLastSyncAt;
    @Column(name = "gbp_sync_error", length = 500)
    private String gbpSyncError;
    /** Cached Business Profile snapshot JSON (rating/reviews/performance/keywords). */
    @Type(type = "text") @Column(name = "gbp_cache_json")
    private String gbpCacheJson;

    /** GEO auto-check tracked queries, one per line (max 10). Null = auto-generated defaults. */
    @Type(type = "text") @Column(name = "geo_queries")
    private String geoQueries;
    /** Weekly GEO auto-check opt-in. Null/false = off (never spend without opt-in). */
    @Column(name = "geo_auto_enabled")
    private Boolean geoAutoEnabled;
    /** When tracked queries / weekly setting were last saved. Null on old rows. */
    @Column(name = "geo_queries_saved_at")
    private Instant geoQueriesSavedAt;
    @Column(name = "geo_last_auto_run_at")
    private Instant geoLastAutoRunAt;
    @Column(name = "geo_last_auto_error", length = 500)
    private String geoLastAutoError;

    /** Business profile captured in the onboarding wizard (step 1). */
    @Type(type = "text")
    @Column(name = "business_description")
    private String businessDescription;
    @Column(name = "business_address", length = 255)
    private String businessAddress;
    @Column(name = "business_phone", length = 32)
    private String businessPhone;
    @Column(name = "business_website", length = 255)
    private String businessWebsite;

    /** Onboarding wizard progress: current step 1-6, comma-separated done/skipped steps. */
    @Column(name = "onboarding_step")
    private Integer onboardingStep;
    @Column(name = "onboarding_done_steps", length = 64)
    private String onboardingDoneSteps;
    @Column(name = "onboarding_skipped_steps", length = 64)
    private String onboardingSkippedSteps;
    @Column(name = "onboarding_completed_at")
    private Instant onboardingCompletedAt;
    /** Industry whose template suggestions were last seeded; guards re-seeding. */
    @Column(name = "onboarding_seeded_industry", length = 32)
    private String onboardingSeededIndustry;
    @Column(name = "onboarding_tested_at")
    private Instant onboardingTestedAt;

    /**
     * Customer payments (deposits/full): this company's OWN Stripe account, so
     * money goes to the company, not the platform. Secret + webhook secret are
     * AES-256-GCM encrypted (ModelKeyCrypto) and never returned to the portal.
     */
    @Type(type = "text")
    @Column(name = "stripe_payments_secret_enc")
    private String stripePaymentsSecretEnc;

    @Type(type = "text")
    @Column(name = "stripe_payments_webhook_secret_enc")
    private String stripePaymentsWebhookSecretEnc;

    /** Checkout methods to offer, comma-separated: card,fpx,grabpay. Null = card,fpx,grabpay. */
    @Column(name = "payments_methods", length = 128)
    private String paymentsMethods;

    /** Default deposit percent staff see prefilled. Null = 30. */
    @Column(name = "payments_deposit_percent")
    private Integer paymentsDepositPercent;

    /** Deposit rule (Payments page, mock 2026-12-23): FIXED, PERCENT or NONE. Null = NONE (never surprise-charge). */
    @Column(name = "payments_deposit_type", length = 16)
    private String paymentsDepositType;
    /** Fixed deposit amount in sen when type=FIXED. */
    @Column(name = "payments_deposit_fixed_sen")
    private Long paymentsDepositFixedSen;
    /** Send the deposit link only after the team confirms the booking. Null = true. */
    @Column(name = "payments_deposit_send_after_confirm")
    private Boolean paymentsDepositSendAfterConfirm;
    /** Auto-refund a paid deposit when the booking is cancelled >24h before the slot. Null = false. */
    @Column(name = "payments_deposit_auto_refund_24h")
    private Boolean paymentsDepositAutoRefund24h;
    /** Release the slot when the deposit link stays unpaid past the window. Null = false. */
    @Column(name = "payments_deposit_release_unpaid")
    private Boolean paymentsDepositReleaseUnpaid;
    /** Unpaid window in hours before release. Null = 3. */
    @Column(name = "payments_deposit_release_hours")
    private Integer paymentsDepositReleaseHours;

    @Column(name = "payments_deposit_pay_within_minutes")
    private Integer paymentsDepositPayWithinMinutes;

    @Column(name = "payments_deposit_free_cancel_hours")
    private Integer paymentsDepositFreeCancelHours;

    @Column(name = "payments_deposit_attendance_mode", length = 20)
    private String paymentsDepositAttendanceMode;

    @Column(name = "payments_deposit_first_booking_free")
    private Boolean paymentsDepositFirstBookingFree;

    @Column(name = "payments_deposit_repeat_noshow_required")
    private Boolean paymentsDepositRepeatNoShowRequired;

    /** Embeddable website chat widget + public booking page. Null/false = off (opt-in). */
    @Column(name = "widget_enabled")
    private Boolean widgetEnabled;
    @Column(name = "booking_page_enabled")
    private Boolean bookingPageEnabled;
    /** Public tenant key embedded in the widget snippet. Not a secret; domain allowlist + rate limits guard it. */
    @Column(name = "widget_key", unique = true, length = 64)
    private String widgetKey;
    /** Comma/newline separated allowed hostnames (example.com, *.example.com). Empty = any domain. */
    @Type(type = "text")
    @Column(name = "widget_domains")
    private String widgetDomains;
    @Column(name = "widget_color", length = 16)
    private String widgetColor;
    @Column(name = "widget_accent", length = 16)
    private String widgetAccent;
    @Column(name = "widget_logo_url", length = 500)
    private String widgetLogoUrl;
    @Column(name = "widget_greeting", length = 500)
    private String widgetGreeting;
    @Type(type = "text")
    @Column(name = "widget_consent_text")
    private String widgetConsentText;

    /** Birthday automation (WhatsApp Campaigns): daily birthday treat to opted-in. */
    @Column(name = "birthday_enabled")
    private Boolean birthdayEnabled;
    @Column(name = "birthday_treat", length = 255)
    private String birthdayTreat;
    @Column(name = "birthday_days_before")
    private Integer birthdayDaysBefore;
    @Column(name = "birthday_template_name", length = 128)
    private String birthdayTemplateName;
    @Column(name = "birthday_last_run_at")
    private Instant birthdayLastRunAt;
    @Column(name = "birthday_last_sent_count")
    private Integer birthdayLastSentCount;
    @Type(type = "text")
    @Column(name = "birthday_last_error")
    private String birthdayLastError;

    /** Recovery automations (P1e, WhatsApp Campaigns): owner-enabled per kind.
     *  All nullable: null = disabled / defaults, so old rows load unchanged. */
    @Column(name = "recovery_no_show_enabled") private Boolean recoveryNoShowEnabled;
    @Column(name = "recovery_no_show_delay_hours") private Integer recoveryNoShowDelayHours;
    @Column(name = "recovery_no_show_daily_cap") private Integer recoveryNoShowDailyCap;
    @Column(name = "recovery_no_show_template_name", length = 128) private String recoveryNoShowTemplateName;
    @Column(name = "recovery_abandoned_enabled") private Boolean recoveryAbandonedEnabled;
    @Column(name = "recovery_abandoned_delay_hours") private Integer recoveryAbandonedDelayHours;
    @Column(name = "recovery_abandoned_daily_cap") private Integer recoveryAbandonedDailyCap;
    @Column(name = "recovery_abandoned_template_name", length = 128) private String recoveryAbandonedTemplateName;
    @Column(name = "recovery_review_enabled") private Boolean recoveryReviewEnabled;
    @Column(name = "recovery_review_delay_hours") private Integer recoveryReviewDelayHours;
    @Column(name = "recovery_review_daily_cap") private Integer recoveryReviewDailyCap;
    @Column(name = "recovery_review_template_name", length = 128) private String recoveryReviewTemplateName;
    /** Optional public review link filled into the review request. */
    @Column(name = "recovery_review_url", length = 500) private String recoveryReviewUrl;
    @Column(name = "recovery_last_run_at") private Instant recoveryLastRunAt;
    @Type(type = "text")
    @Column(name = "recovery_last_error") private String recoveryLastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /** A null flag on an inactive row is the older soft delete, so that company stays off the list. */
    public boolean isRemoved() {
        if (removed != null) {
            return removed.booleanValue();
        }
        return !active;
    }
    public void setRemoved(boolean removed) { this.removed = Boolean.valueOf(removed); }
    public String getKnowledgePlan() {
        if (knowledgePlan == null || knowledgePlan.trim().isEmpty()) {
            return "REGULAR";
        }
        return knowledgePlan.trim().toUpperCase();
    }

    /** free, sprout, grove, or canopy. A blank or unknown value is sprout. */
    public static String colonyOrDefault(String value) {
        if (value == null) {
            return "sprout";
        }
        String code = value.trim().toLowerCase();
        if ("free".equals(code) || "sprout".equals(code) || "grove".equals(code) || "canopy".equals(code)) {
            return code;
        }
        return "sprout";
    }

    public String getColony() { return colonyOrDefault(colony); }
    public void setColony(String colony) { this.colony = colonyOrDefault(colony); }
    public String getIndustryTemplate() {
        return industryTemplate == null || industryTemplate.trim().isEmpty() ? "beauty" : industryTemplate;
    }
    public boolean isSkillQualify() { return skillQualify == null || skillQualify.booleanValue(); }
    public void setSkillQualify(boolean skillQualify) { this.skillQualify = Boolean.valueOf(skillQualify); }
    public boolean isSkillBook() { return skillBook == null || skillBook.booleanValue(); }
    public void setSkillBook(boolean skillBook) { this.skillBook = Boolean.valueOf(skillBook); }
    public boolean isSkillFollowUp() { return skillFollowUp != null && skillFollowUp.booleanValue(); }
    public void setSkillFollowUp(boolean skillFollowUp) { this.skillFollowUp = Boolean.valueOf(skillFollowUp); }
    public boolean isSkillHandoff() { return skillHandoff != null && skillHandoff.booleanValue(); }
    public void setSkillHandoff(boolean skillHandoff) { this.skillHandoff = Boolean.valueOf(skillHandoff); }
    public boolean isVoiceCold() { return voiceCold != null && voiceCold.booleanValue(); }
    public void setVoiceCold(boolean voiceCold) { this.voiceCold = Boolean.valueOf(voiceCold); }
    public boolean isVoicePostTreatment() { return voicePostTreatment != null && voicePostTreatment.booleanValue(); }
    public void setVoicePostTreatment(boolean voicePostTreatment) { this.voicePostTreatment = Boolean.valueOf(voicePostTreatment); }
    public boolean isVoiceWinBack() { return voiceWinBack != null && voiceWinBack.booleanValue(); }
    public void setVoiceWinBack(boolean voiceWinBack) { this.voiceWinBack = Boolean.valueOf(voiceWinBack); }
    public boolean isSkillFaq() { return skillFaq == null || skillFaq.booleanValue(); }
    public void setSkillFaq(boolean skillFaq) { this.skillFaq = Boolean.valueOf(skillFaq); }
    public boolean isSkillPayment() { return skillPayment == null || skillPayment.booleanValue(); }
    public void setSkillPayment(boolean skillPayment) { this.skillPayment = Boolean.valueOf(skillPayment); }
    public boolean isSocialCommentAutoReply() {
        return socialCommentAutoReply != null && socialCommentAutoReply.booleanValue();
    }
    public void setSocialCommentAutoReply(boolean socialCommentAutoReply) {
        this.socialCommentAutoReply = Boolean.valueOf(socialCommentAutoReply);
    }
    public boolean isSocialAutoPost() {
        return socialAutoPost != null && socialAutoPost.booleanValue();
    }
    public void setSocialAutoPost(boolean socialAutoPost) {
        this.socialAutoPost = Boolean.valueOf(socialAutoPost);
    }
    public int getSocialAutoPostHourOrDefault() {
        if (socialAutoPostHour == null) {
            return 9;
        }
        int hour = socialAutoPostHour.intValue();
        if (hour < 0 || hour > 23) {
            return 9;
        }
        return hour;
    }
    public int getSocialAutoPostMinuteOrDefault() {
        if (socialAutoPostMinute == null) {
            return 0;
        }
        int minute = socialAutoPostMinute.intValue();
        if (minute < 0 || minute > 59) {
            return 0;
        }
        return minute;
    }
    public int getChatSessionMinutes() { return TimeoutPolicy.chatMinutes(chatSessionMinutes); }
    public void setChatSessionMinutes(int chatSessionMinutes) {
        this.chatSessionMinutes = Integer.valueOf(TimeoutPolicy.requireChatMinutes(chatSessionMinutes));
    }
    public int getIdleMinutes() {
        if (idleMinutes == null) {
            return TimeoutPolicy.DEFAULT_IDLE_MINUTES;
        }
        return TimeoutPolicy.idleMinutes(idleMinutes.intValue());
    }
    public void setIdleMinutes(int idleMinutes) {
        this.idleMinutes = Integer.valueOf(TimeoutPolicy.requireIdleMinutes(idleMinutes));
    }
    public boolean isGoogleConnected() {
        return googleRefreshToken != null && !googleRefreshToken.isEmpty();
    }

    /** Null means on — live slot confirm is the default for new and existing clinics. */
    public boolean isBookingAutoConfirm() {
        return bookingAutoConfirm == null || bookingAutoConfirm.booleanValue();
    }

    public void setBookingAutoConfirm(boolean bookingAutoConfirm) {
        this.bookingAutoConfirm = Boolean.valueOf(bookingAutoConfirm);
    }

    public boolean hasActiveSubscription() {
        if (subscriptionStatus != SubscriptionStatus.TRIALING && subscriptionStatus != SubscriptionStatus.ACTIVE) {
            return false;
        }
        return subscriptionEndsAt == null || !subscriptionEndsAt.isBefore(Instant.now());
    }
}
