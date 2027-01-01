package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import lombok.AccessLevel;
import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "lead", indexes = {
        @Index(name = "idx_lead_tenant_wa", columnList = "tenant_id,wa_user")
})
@Getter
@Setter
public class Lead {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;

    /** Cross-channel customer identity. Null on rows from before merging. */
    @Column(name = "customer_id")
    private Long customerId;

    @Column(length = 191)
    private String email;

    @Column(name = "wa_user", nullable = false, length = 191)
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
    @Getter(AccessLevel.NONE)
    private Boolean handover = Boolean.FALSE;

    @Column(name = "handover_reason", length = 64)
    private String handoverReason;

    /** JSON object of answers for custom intake questions. */
    @Column(name = "custom_answers", columnDefinition = "text")
    private String customAnswers;

    /** Field key of the intake question the bot just asked. */
    @Column(name = "intake_pending", length = 64)
    private String intakePending;

    /** whatsapp, facebook, instagram or website. Empty means WhatsApp. */
    @Column(length = 16)
    private String channel;

    /** WhatsApp business-scoped user ID (username customers may hide their number). */
    @Column(name = "wa_bsuid", length = 191)
    private String waBsuid;

    /** WhatsApp username, e.g. darryldrazen, when the customer adopted one. */
    @Column(name = "wa_username", length = 128)
    private String waUsername;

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

    /** Stamps on this customer's card. Null means zero. */
    @Column(name = "loyalty_stamps")
    private Integer loyaltyStamps;

    /**
     * WhatsApp marketing opt-in. True = consented, false = opted out (STOP),
     * null = never recorded. Campaigns only send to true; opt-out is always honoured.
     */
    @Column(name = "wa_opt_in")
    private Boolean waOptIn;

    @Column(name = "wa_opt_in_at")
    private Instant waOptInAt;

    /** keyword, staff, bulk-staff, import. */
    @Column(name = "wa_opt_in_source", length = 32)
    private String waOptInSource;

    /** Privacy consent captured on the website widget / booking page. */
    @Column(name = "web_consent_at")
    private Instant webConsentAt;
    @Column(name = "web_consent_source", length = 64)
    private String webConsentSource;

    /** Birthday yyyy-MM-dd (year may be a placeholder when only day/month known). */
    @Column(name = "birthday", length = 10)
    private String birthday;

    /** Last calendar year a birthday treat was sent — dedupe, one per year. */
    @Column(name = "birthday_last_sent_year")
    private Integer birthdayLastSentYear;

    /** When the bot last asked for WhatsApp opt-in (ask once, never nag). */
    @Column(name = "wa_opt_in_asked_at")
    private Instant waOptInAskedAt;

    /** Team-inbox assignee (portal user id). Null = unassigned / old rows. */
    @Column(name = "assigned_user_id")
    private Long assignedUserId;

    @Column(name = "assigned_at")
    private Instant assignedAt;

    /** First human reply ever recorded by the team inbox. Null on old rows. */
    @Column(name = "first_staff_response_at")
    private Instant firstStaffResponseAt;

    /** P2 ad attribution, first-touch only. All nullable: old leads have none. */
    @Column(name = "ad_platform", length = 32)
    private String adPlatform;
    @Column(name = "ad_id", length = 128)
    private String adId;
    @Column(name = "ad_campaign", length = 255)
    private String adCampaign;
    /** ctwa_clid / fbclid / ttclid, whichever the ad click carried. */
    @Column(name = "click_id", length = 512)
    private String clickId;
    @Column(name = "utm_source", length = 128)
    private String utmSource;
    @Column(name = "utm_medium", length = 128)
    private String utmMedium;
    @Column(name = "utm_campaign", length = 255)
    private String utmCampaign;
    @Column(name = "attribution_at")
    private Instant attributionAt;

    @Column(name = "last_message_at")
    private Instant lastMessageAt = Instant.now();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public boolean isHandover() { return Boolean.TRUE.equals(handover); }
}
