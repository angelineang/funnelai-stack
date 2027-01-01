package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "chat_log")
@Getter
@Setter
public class ChatLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "wa_user", nullable = false, length = 191)
    private String waUser;

    @Type(type = "text")
    @Column(nullable = false)
    private String question;

    @Type(type = "text")
    @Column(nullable = false)
    private String answer;

    @Column(name = "question_media_kind", length = 24)
    private String questionMediaKind;
    @Type(type = "text") @Column(name = "question_transcript")
    private String questionTranscript;
    @Column(name = "detected_language", length = 32)
    private String detectedLanguage;
    @Column(name = "question_audio_mime", length = 80)
    private String questionAudioMime;
    @Type(type = "text") @Column(name = "question_audio_base64")
    private String questionAudioBase64;
    @Column(name = "answer_media_kind", length = 24)
    private String answerMediaKind;
    @Type(type = "text") @Column(name = "answer_transcript")
    private String answerTranscript;
    @Column(name = "answer_audio_mime", length = 80)
    private String answerAudioMime;
    @Type(type = "text") @Column(name = "answer_audio_base64")
    private String answerAudioBase64;

    @Column(length = 32)
    private String emotion;

    @Column(name = "cache_hit", nullable = false)
    private boolean cacheHit;

    @Column(name = "tokens_used", nullable = false)
    private int tokensUsed;

    /**
     * Auxiliary rerank usage for this reply (complex questions only, tiered routing).
     * Estimated tokens, kept OUT of tokens_used so LLM cost is not distorted.
     * Default 0 so pre-existing rows migrate and load as "no rerank recorded".
     */
    @Column(name = "rerank_calls", nullable = false, columnDefinition = "integer not null default 0")
    private int rerankCalls;

    @Column(name = "rerank_failures", nullable = false, columnDefinition = "integer not null default 0")
    private int rerankFailures;

    @Column(name = "rerank_documents", nullable = false, columnDefinition = "integer not null default 0")
    private int rerankDocuments;

    @Column(name = "rerank_estimated_tokens", nullable = false, columnDefinition = "integer not null default 0")
    private int rerankEstimatedTokens;

    @Column(name = "rerank_latency_ms", nullable = false, columnDefinition = "integer not null default 0")
    private int rerankLatencyMs;

    /** Staff thumbs on this reply: up, down, or null when not rated. */
    @Column(length = 16)
    private String rating;

    /**
     * Why the thumb was given: model (affects route score) or knowledge (RAG / knowledge base;
     * stored on the message but does not move model route scores). Null when not rated.
     */
    @Column(name = "rating_reason", length = 16)
    private String ratingReason;

    /** True when this reply had little or no retrieved knowledge (or the LLM call failed). */
    @Column(name = "low_confidence", nullable = false, columnDefinition = "boolean not null default false")
    private boolean lowConfidence;

    /** Agent that wrote this answer. Null for staff notes and replies with no agent. */
    @Column(name = "chatbot_agent_id")
    private Long chatbotAgentId;

    @Column(name = "chatbot_agent_name", length = 128)
    private String chatbotAgentName;

    /** Provider id that wrote this reply, such as openai or gemini. Null when no model wrote it. */
    @Column(name = "reply_model", length = 32)
    private String replyModel;

    /** Routing rule the customer's message fell under. Null when the reply cannot be scored. */
    @Column(name = "route_stage", length = 16)
    private String routeStage;

    /** Coarse intent label (price/booking/stamp/...) for token-usage reporting. Null on old rows. */
    @Column(length = 32)
    private String intent;

    /** True when answered without an LLM (template/DB answer, 0 tokens). */
    @Column(name = "deterministic", nullable = false, columnDefinition = "boolean not null default false")
    private boolean deterministic;

    /** answered / cache / deterministic / clarify / handover / greeting. Null on old rows. */
    @Column(length = 24)
    private String outcome;

    /** External message id (e.g. Messenger mid) for imported-history dedupe. Null for live turns. */
    @Column(name = "external_id", length = 512)
    private String externalId;

    /** Provider id of the outbound reply (Messenger/IG mid). Conversation sync
     *  dedupes the Page-sent copy against this instead of importing the bot's
     *  own reply a second time. Null on old/imported rows. */
    @Column(name = "outbound_external_id", length = 512)
    private String outboundExternalId;

    /**
     * Stage B context-budget record for this reply (estimated tokens per
     * bucket: system/rules/evidence/question/answer reserve, passages
     * packed/dropped). Null on old rows and non-RAG replies.
     */
    @Type(type = "text")
    @Column(name = "context_budget")
    private String contextBudget;

    /**
     * Stage C staff-only retrieval trace JSON for this reply: chunk ids,
     * titles, section, version/effective, vector/keyword/rerank scores,
     * model/route, knowledge version and context budget. Null on old rows,
     * staff replies and deterministic answers that never retrieved — the
     * portal shows an honest "no trace recorded" state for those. Never
     * sent to customers.
     */
    @Type(type = "text")
    @Column(name = "retrieval_trace")
    private String retrievalTrace;

    /** PLATFORM (Smart Routing credits) or BYOK (tenant's own key). Null on old rows. */
    @Column(name = "key_source", length = 16)
    private String keySource;

    /** sent / failed / mock for the outbound reply. Null on old/imported rows. */
    @Column(name = "delivery_status", length = 16)
    private String deliveryStatus;

    /** Sanitised provider error when delivery_status=failed. Never contains tokens. */
    @Type(type = "text")
    @Column(name = "delivery_error")
    private String deliveryError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

}
