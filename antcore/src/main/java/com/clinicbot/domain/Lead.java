package com.clinicbot.domain;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "lead", indexes = {
        @Index(name = "idx_lead_tenant_wa", columnList = "tenant_id,wa_user")
})
public class Lead {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "wa_user", nullable = false, length = 64)
    private String waUser;

    @Column(length = 128)
    private String name;

    @Column(length = 64)
    private String phone;

    /** Optional Malaysian identity card number. Not required to book. */
    @Column(name = "ic", length = 20)
    private String ic;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private LeadStatus status = LeadStatus.NEW;

    @Column(name = "interest_treatment", length = 255)
    private String interestTreatment;

    @Column(length = 128)
    private String campaign;

    @Column(name = "preferred_slot", length = 128)
    private String preferredSlot;

    @Column(name = "converted", nullable = false)
    private boolean converted = false;

    @Column(length = 16)
    private String age;

    @Column(length = 32)
    private String gender;

    @Column(length = 128)
    private String location;

    @Column(length = 128)
    private String occupation;

    @Column(name = "main_concern", length = 500)
    private String mainConcern;

    @Column(length = 64)
    private String budget;

    @Column(name = "preferred_day", length = 64)
    private String preferredDay;

    @Column(name = "preferred_time", length = 64)
    private String preferredTime;

    @Column(name = "referral_source", length = 128)
    private String referralSource;

    /** first or existing */
    @Column(name = "visit_type", length = 16)
    private String visitType;

    @Column(name = "previous_treatments", length = 500)
    private String previousTreatments;

    @Enumerated(EnumType.STRING)
    @Column(name = "lead_type", length = 16)
    private LeadType leadType;

    /** Comma-separated CRM tag labels already stored on this lead. */
    @Column(name = "crm_tags", length = 500)
    private String crmTags;

    @Column(name = "handover")
    private Boolean handover = Boolean.FALSE;

    @Column(name = "handover_reason", length = 64)
    private String handoverReason;

    /** JSON object of answers for custom intake questions. */
    @Column(name = "custom_answers", columnDefinition = "text")
    private String customAnswers;

    /** Field key of the intake question the bot just asked. */
    @Column(name = "intake_pending", length = 64)
    private String intakePending;

    /** whatsapp or facebook. Empty means WhatsApp. */
    @Column(length = 16)
    private String channel;

    @Column(name = "handover_at")
    private Instant handoverAt;

    /** Chatbot that answers this conversation. Null until one company agent is chosen. */
    @Column(name = "chatbot_agent_id")
    private Long chatbotAgentId;

    /**
     * When this agent session stops if the customer does not write again.
     * A value with no agent id means the last session already closed.
     */
    @Column(name = "chatbot_agent_until")
    private Instant chatbotAgentUntil;

    /**
     * False when this open session still owes the customer an introduction.
     * Null on older sessions, which are not introduced mid-conversation.
     */
    @Column(name = "chatbot_agent_introduced")
    private Boolean chatbotAgentIntroduced;

    @Column(name = "last_message_at")
    private Instant lastMessageAt = Instant.now();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getWaUser() { return waUser; }
    public void setWaUser(String waUser) { this.waUser = waUser; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getIc() { return ic; }
    public void setIc(String ic) { this.ic = ic; }
    public LeadStatus getStatus() { return status; }
    public void setStatus(LeadStatus status) { this.status = status; }
    public String getInterestTreatment() { return interestTreatment; }
    public void setInterestTreatment(String interestTreatment) { this.interestTreatment = interestTreatment; }
    public String getCampaign() { return campaign; }
    public void setCampaign(String campaign) { this.campaign = campaign; }
    public String getPreferredSlot() { return preferredSlot; }
    public void setPreferredSlot(String preferredSlot) { this.preferredSlot = preferredSlot; }
    public boolean isConverted() { return converted; }
    public void setConverted(boolean converted) { this.converted = converted; }
    public String getAge() { return age; }
    public void setAge(String age) { this.age = age; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public String getOccupation() { return occupation; }
    public void setOccupation(String occupation) { this.occupation = occupation; }
    public String getMainConcern() { return mainConcern; }
    public void setMainConcern(String mainConcern) { this.mainConcern = mainConcern; }
    public String getBudget() { return budget; }
    public void setBudget(String budget) { this.budget = budget; }
    public String getPreferredDay() { return preferredDay; }
    public void setPreferredDay(String preferredDay) { this.preferredDay = preferredDay; }
    public String getPreferredTime() { return preferredTime; }
    public void setPreferredTime(String preferredTime) { this.preferredTime = preferredTime; }
    public String getReferralSource() { return referralSource; }
    public void setReferralSource(String referralSource) { this.referralSource = referralSource; }
    public String getVisitType() { return visitType; }
    public void setVisitType(String visitType) { this.visitType = visitType; }
    public String getPreviousTreatments() { return previousTreatments; }
    public void setPreviousTreatments(String previousTreatments) { this.previousTreatments = previousTreatments; }
    public LeadType getLeadType() { return leadType; }
    public void setLeadType(LeadType leadType) { this.leadType = leadType; }
    public String getCrmTags() { return crmTags; }
    public void setCrmTags(String crmTags) { this.crmTags = crmTags; }
    public boolean isHandover() { return Boolean.TRUE.equals(handover); }
    public void setHandover(boolean handover) { this.handover = handover; }
    public String getHandoverReason() { return handoverReason; }
    public void setHandoverReason(String handoverReason) { this.handoverReason = handoverReason; }
    public String getCustomAnswers() { return customAnswers; }
    public void setCustomAnswers(String customAnswers) { this.customAnswers = customAnswers; }
    public String getIntakePending() { return intakePending; }
    public void setIntakePending(String intakePending) { this.intakePending = intakePending; }
    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }
    public Instant getHandoverAt() { return handoverAt; }
    public void setHandoverAt(Instant handoverAt) { this.handoverAt = handoverAt; }
    public Long getChatbotAgentId() { return chatbotAgentId; }
    public void setChatbotAgentId(Long chatbotAgentId) { this.chatbotAgentId = chatbotAgentId; }
    public Instant getChatbotAgentUntil() { return chatbotAgentUntil; }
    public void setChatbotAgentUntil(Instant chatbotAgentUntil) { this.chatbotAgentUntil = chatbotAgentUntil; }
    public Boolean getChatbotAgentIntroduced() { return chatbotAgentIntroduced; }
    public void setChatbotAgentIntroduced(Boolean chatbotAgentIntroduced) { this.chatbotAgentIntroduced = chatbotAgentIntroduced; }
    public Instant getLastMessageAt() { return lastMessageAt; }
    public void setLastMessageAt(Instant lastMessageAt) { this.lastMessageAt = lastMessageAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
