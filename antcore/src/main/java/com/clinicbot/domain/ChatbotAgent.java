package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import java.time.Instant;

/** A chatbot created for one signed-in company. */
@Entity
@Table(name = "chatbot_agent")
@Getter
@Setter
public class ChatbotAgent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(length = 128)
    private String industry;

    @Column(nullable = false, length = 16)
    private String language = "en";

    @Column(name = "llm_provider", nullable = false, length = 64)
    private String llmProvider;

    @Column(length = 1000)
    private String greeting;

    @Column(nullable = false, length = 128)
    private String personality;

    @Type(type = "text")
    @Column(name = "business_context")
    private String businessContext;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

}
