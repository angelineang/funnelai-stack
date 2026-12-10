package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "unanswered")
@Getter
@Setter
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

}
