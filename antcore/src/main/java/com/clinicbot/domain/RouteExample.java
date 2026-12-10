package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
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
@Getter
@Setter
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

}
