package com.clinicbot.domain;

import com.clinicbot.util.TimeoutPolicy;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "tenant")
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
    private Boolean removed;

    /** Clinic WhatsApp business number / Meta phone number id mapping key */
    @Column(name = "whatsapp_from", nullable = false, unique = true, length = 64)
    private String whatsappFrom;

    @Column(name = "meta_phone_number_id", length = 64)
    private String metaPhoneNumberId;

    @Column(nullable = false, length = 16)
    private String locale = "en";

    @Type(type = "text")
    @Column(name = "persona_prompt", nullable = false)
    private String personaPrompt;

    @Column(name = "emotion_enabled", nullable = false)
    private boolean emotionEnabled = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "llm_mode", nullable = false, length = 16)
    private LlmMode llmMode = LlmMode.PLATFORM;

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

    /** REGULAR is 10 stored items, PREMIUM is 20, VIP is unlimited. */
    @Column(name = "knowledge_plan", length = 16)
    private String knowledgePlan;

    /** Colony size: sprout, grove, or canopy. */
    @Column(name = "colony", length = 16)
    private String colony;

    @Column(name = "billing_email", length = 255)
    private String billingEmail;

    /** JSON map of stack role to engine id. Empty means the platform default. */
    @Type(type = "text")
    @Column(name = "engine_stack")
    private String engineStack;

    /** Industry template id. Null means the loaded Beauty and wellness demo. */
    @Column(name = "industry_template", length = 32)
    private String industryTemplate;

    /** JSON array of staff strategy prompts for this company. */
    @Type(type = "text")
    @Column(name = "funnel_strategies")
    private String funnelStrategies;

    /** Null on rows created before these columns means the skill default (qualify and book on). */
    @Column(name = "skill_qualify")
    private Boolean skillQualify = Boolean.TRUE;

    @Column(name = "skill_book")
    private Boolean skillBook = Boolean.TRUE;

    @Column(name = "skill_follow_up")
    private Boolean skillFollowUp = Boolean.FALSE;

    @Column(name = "skill_handoff")
    private Boolean skillHandoff = Boolean.FALSE;

    /** Which stored follow-ups would be spoken. A call is not placed from these flags. */
    @Column(name = "voice_cold")
    private Boolean voiceCold = Boolean.FALSE;

    @Column(name = "voice_post_treatment")
    private Boolean voicePostTreatment = Boolean.FALSE;

    @Column(name = "voice_win_back")
    private Boolean voiceWinBack = Boolean.FALSE;

    /**
     * Brand-voice chip: en, ms, zh, manglish, or yue.
     * Null means the chip follows {@link #locale}. Optional so existing rows still start.
     */
    @Column(name = "brand_voice", length = 32)
    private String brandVoice;

    /** Product and service answers. Null on older rows means on. */
    @Column(name = "skill_faq")
    private Boolean skillFaq = Boolean.TRUE;

    /** Preference only. Null on older rows means on. This flag does not charge a card. */
    @Column(name = "skill_payment")
    private Boolean skillPayment = Boolean.TRUE;

    /** WhatsApp number that receives booking requests and handover alerts. Empty means dashboard only. */
    @Column(name = "receptionist_whatsapp", length = 32)
    private String receptionistWhatsapp;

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
    private Integer chatSessionMinutes;

    /**
     * Minutes with no portal use before this company's sign-in is cleared.
     * Null on rows created before this column means 10 minutes.
     */
    @Column(name = "idle_minutes")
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

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public String getReceptionistWhatsapp() { return receptionistWhatsapp; }
    public void setReceptionistWhatsapp(String receptionistWhatsapp) { this.receptionistWhatsapp = receptionistWhatsapp; }
    public String getIntakeQuestions() { return intakeQuestions; }
    public void setIntakeQuestions(String intakeQuestions) { this.intakeQuestions = intakeQuestions; }
    public String getHandoverRules() { return handoverRules; }
    public void setHandoverRules(String handoverRules) { this.handoverRules = handoverRules; }
    public String getCrmTagList() { return crmTagList; }
    public void setCrmTagList(String crmTagList) { this.crmTagList = crmTagList; }
    public String getLogoMime() { return logoMime; }
    public void setLogoMime(String logoMime) { this.logoMime = logoMime; }
    public String getLogoBase64() { return logoBase64; }
    public void setLogoBase64(String logoBase64) { this.logoBase64 = logoBase64; }
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    /** A null flag on an inactive row is the older soft delete, so that company stays off the list. */
    public boolean isRemoved() {
        if (removed != null) {
            return removed.booleanValue();
        }
        return !active;
    }
    public void setRemoved(boolean removed) { this.removed = Boolean.valueOf(removed); }
    public String getWhatsappFrom() { return whatsappFrom; }
    public void setWhatsappFrom(String whatsappFrom) { this.whatsappFrom = whatsappFrom; }
    public String getMetaPhoneNumberId() { return metaPhoneNumberId; }
    public void setMetaPhoneNumberId(String metaPhoneNumberId) { this.metaPhoneNumberId = metaPhoneNumberId; }
    public String getLocale() { return locale; }
    public void setLocale(String locale) { this.locale = locale; }
    public String getPersonaPrompt() { return personaPrompt; }
    public void setPersonaPrompt(String personaPrompt) { this.personaPrompt = personaPrompt; }
    public boolean isEmotionEnabled() { return emotionEnabled; }
    public void setEmotionEnabled(boolean emotionEnabled) { this.emotionEnabled = emotionEnabled; }
    public LlmMode getLlmMode() { return llmMode; }
    public void setLlmMode(LlmMode llmMode) { this.llmMode = llmMode; }
    public String getLlmModel() { return llmModel; }
    public void setLlmModel(String llmModel) { this.llmModel = llmModel; }
    public int getTokenQuotaMonth() { return tokenQuotaMonth; }
    public void setTokenQuotaMonth(int tokenQuotaMonth) { this.tokenQuotaMonth = tokenQuotaMonth; }
    public String getKbIndex() { return kbIndex; }
    public void setKbIndex(String kbIndex) { this.kbIndex = kbIndex; }
    public String getQaIndex() { return qaIndex; }
    public void setQaIndex(String qaIndex) { this.qaIndex = qaIndex; }
    public String getKnowledgePlan() {
        if (knowledgePlan == null || knowledgePlan.trim().isEmpty()) {
            return "REGULAR";
        }
        return knowledgePlan.trim().toUpperCase();
    }
    public void setKnowledgePlan(String knowledgePlan) { this.knowledgePlan = knowledgePlan; }

    /** sprout, grove, or canopy. A blank or unknown value is sprout. */
    public static String colonyOrDefault(String value) {
        if (value == null) {
            return "sprout";
        }
        String code = value.trim().toLowerCase();
        if ("sprout".equals(code) || "grove".equals(code) || "canopy".equals(code)) {
            return code;
        }
        return "sprout";
    }

    public String getColony() { return colonyOrDefault(colony); }
    public void setColony(String colony) { this.colony = colonyOrDefault(colony); }
    public SubscriptionPlan getSubscriptionPlan() { return subscriptionPlan; }
    public void setSubscriptionPlan(SubscriptionPlan subscriptionPlan) { this.subscriptionPlan = subscriptionPlan; }
    public SubscriptionStatus getSubscriptionStatus() { return subscriptionStatus; }
    public void setSubscriptionStatus(SubscriptionStatus subscriptionStatus) { this.subscriptionStatus = subscriptionStatus; }
    public String getStripeCustomerId() { return stripeCustomerId; }
    public void setStripeCustomerId(String stripeCustomerId) { this.stripeCustomerId = stripeCustomerId; }
    public String getStripeSubscriptionId() { return stripeSubscriptionId; }
    public void setStripeSubscriptionId(String stripeSubscriptionId) { this.stripeSubscriptionId = stripeSubscriptionId; }
    public Instant getSubscriptionEndsAt() { return subscriptionEndsAt; }
    public void setSubscriptionEndsAt(Instant subscriptionEndsAt) { this.subscriptionEndsAt = subscriptionEndsAt; }
    public String getBillingEmail() { return billingEmail; }
    public void setBillingEmail(String billingEmail) { this.billingEmail = billingEmail; }
    public String getEngineStack() { return engineStack; }
    public void setEngineStack(String engineStack) { this.engineStack = engineStack; }
    public String getIndustryTemplate() {
        return industryTemplate == null || industryTemplate.trim().isEmpty() ? "beauty" : industryTemplate;
    }
    public void setIndustryTemplate(String industryTemplate) { this.industryTemplate = industryTemplate; }
    public String getFunnelStrategies() { return funnelStrategies; }
    public void setFunnelStrategies(String funnelStrategies) { this.funnelStrategies = funnelStrategies; }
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
    public String getBrandVoice() { return brandVoice; }
    public void setBrandVoice(String brandVoice) { this.brandVoice = brandVoice; }
    public boolean isSkillFaq() { return skillFaq == null || skillFaq.booleanValue(); }
    public void setSkillFaq(boolean skillFaq) { this.skillFaq = Boolean.valueOf(skillFaq); }
    public boolean isSkillPayment() { return skillPayment == null || skillPayment.booleanValue(); }
    public void setSkillPayment(boolean skillPayment) { this.skillPayment = Boolean.valueOf(skillPayment); }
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
    public String getGoogleAccessToken() { return googleAccessToken; }
    public void setGoogleAccessToken(String googleAccessToken) { this.googleAccessToken = googleAccessToken; }
    public String getGoogleRefreshToken() { return googleRefreshToken; }
    public void setGoogleRefreshToken(String googleRefreshToken) { this.googleRefreshToken = googleRefreshToken; }
    public Instant getGoogleTokenExpiry() { return googleTokenExpiry; }
    public void setGoogleTokenExpiry(Instant googleTokenExpiry) { this.googleTokenExpiry = googleTokenExpiry; }
    public boolean isGoogleConnected() {
        return googleRefreshToken != null && !googleRefreshToken.isEmpty();
    }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public boolean hasActiveSubscription() {
        if (subscriptionStatus != SubscriptionStatus.TRIALING && subscriptionStatus != SubscriptionStatus.ACTIVE) {
            return false;
        }
        return subscriptionEndsAt == null || !subscriptionEndsAt.isBefore(Instant.now());
    }
}
