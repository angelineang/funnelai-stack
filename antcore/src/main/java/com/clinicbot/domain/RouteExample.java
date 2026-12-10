package com.clinicbot.domain;

import org.hibernate.annotations.Type;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Index;
import javax.persistence.Table;
import java.time.Instant;

/**
 * One rated bot reply, kept so a new question can be matched to similar past ones.
 * Holds the question's embedding and the verdict, never the question or answer text.
 * Shared by every company in the same industry.
 */
@Entity
@Table(name = "route_example", indexes = {
        @Index(name = "idx_route_example_created", columnList = "created_at")
})
public class RouteExample {

    /** Same id as the rated chat_log row, so one reply has at most one example. */
    @Id
    @Column(name = "chat_log_id")
    private Long chatLogId;

    @Column(nullable = false, length = 32)
    private String industry;

    @Column(nullable = false, length = 32)
    private String model;

    @Column(nullable = false)
    private boolean good;

    @Type(type = "text")
    @Column(name = "embedding_json", nullable = false)
    private String embeddingJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getChatLogId() { return chatLogId; }
    public void setChatLogId(Long chatLogId) { this.chatLogId = chatLogId; }
    public String getIndustry() { return industry; }
    public void setIndustry(String industry) { this.industry = industry; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public boolean isGood() { return good; }
    public void setGood(boolean good) { this.good = good; }
    public String getEmbeddingJson() { return embeddingJson; }
    public void setEmbeddingJson(String embeddingJson) { this.embeddingJson = embeddingJson; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
