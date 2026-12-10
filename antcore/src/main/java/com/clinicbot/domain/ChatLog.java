package com.clinicbot.domain;

import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "chat_log")
public class ChatLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "wa_user", length = 64)
    private String waUser;

    @Type(type = "text")
    @Column(nullable = false)
    private String question;

    @Type(type = "text")
    @Column(nullable = false)
    private String answer;

    @Column(length = 32)
    private String emotion;

    @Column(name = "cache_hit", nullable = false)
    private boolean cacheHit;

    @Column(name = "tokens_used", nullable = false)
    private int tokensUsed;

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
    @Column(name = "low_confidence", nullable = false)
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

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getWaUser() { return waUser; }
    public void setWaUser(String waUser) { this.waUser = waUser; }
    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }
    public String getEmotion() { return emotion; }
    public void setEmotion(String emotion) { this.emotion = emotion; }
    public boolean isCacheHit() { return cacheHit; }
    public void setCacheHit(boolean cacheHit) { this.cacheHit = cacheHit; }
    public int getTokensUsed() { return tokensUsed; }
    public void setTokensUsed(int tokensUsed) { this.tokensUsed = tokensUsed; }
    public String getRating() { return rating; }
    public void setRating(String rating) { this.rating = rating; }
    public String getRatingReason() { return ratingReason; }
    public void setRatingReason(String ratingReason) { this.ratingReason = ratingReason; }
    public boolean isLowConfidence() { return lowConfidence; }
    public void setLowConfidence(boolean lowConfidence) { this.lowConfidence = lowConfidence; }
    public Long getChatbotAgentId() { return chatbotAgentId; }
    public void setChatbotAgentId(Long chatbotAgentId) { this.chatbotAgentId = chatbotAgentId; }
    public String getChatbotAgentName() { return chatbotAgentName; }
    public void setChatbotAgentName(String chatbotAgentName) { this.chatbotAgentName = chatbotAgentName; }
    public String getReplyModel() { return replyModel; }
    public void setReplyModel(String replyModel) { this.replyModel = replyModel; }
    public String getRouteStage() { return routeStage; }
    public void setRouteStage(String routeStage) { this.routeStage = routeStage; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
