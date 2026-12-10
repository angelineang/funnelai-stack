package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;
import java.time.Instant;

/**
 * How one model's replies were judged for one industry and one routing rule.
 * Shared by every company in that industry. Holds counts only, never chat text.
 */
@Entity
@Table(name = "route_score", uniqueConstraints = {
        @UniqueConstraint(name = "uk_route_score", columnNames = {"industry", "stage", "model"})
})
@Getter
@Setter
public class RouteScore {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Industry template id (required). Blank legacy values use other. */
    @Column(nullable = false, length = 32)
    private String industry;

    /** PHOTO, CHINESE, TECHNICAL, or GENERAL. */
    @Column(nullable = false, length = 16)
    private String stage;

    /** Provider id, such as openai or gemini. */
    @Column(nullable = false, length = 32)
    private String model;

    @Column(nullable = false)
    private int good;

    @Column(nullable = false)
    private int bad;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

}
