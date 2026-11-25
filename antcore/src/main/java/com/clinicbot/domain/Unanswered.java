package com.clinicbot.domain;

import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "unanswered")
public class Unanswered {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Type(type = "text")
    @Column(nullable = false)
    private String question;

    @Column(name = "hit_count", nullable = false)
    private int hitCount = 1;

    @Column(name = "last_asked_at", nullable = false)
    private Instant lastAskedAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public int getHitCount() { return hitCount; }
    public void setHitCount(int hitCount) { this.hitCount = hitCount; }
    public Instant getLastAskedAt() { return lastAskedAt; }
    public void setLastAskedAt(Instant lastAskedAt) { this.lastAskedAt = lastAskedAt; }
}
