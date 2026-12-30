package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Type;

import javax.persistence.*;
import java.time.Instant;

/**
 * Stage C: one stored bot-eval run per tenant, so staff can see whether
 * retrieval/groundedness improved or regressed after a knowledge, prompt or
 * model change. New table only (Hibernate ddl-auto=update creates it);
 * existing rows and old databases are untouched.
 */
@Entity
@Table(name = "bot_eval_run")
@Getter
@Setter
public class BotEvalRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false)
    private int total;

    @Column(nullable = false)
    private int passed;

    @Column(nullable = false)
    private double accuracy;

    /** -1 when no case in the run declared expected evidence. */
    @Column(name = "recall_at_20", nullable = false)
    private double recallAt20;

    @Column(name = "ndcg_at_10", nullable = false)
    private double ndcgAt10;

    @Column(name = "citation_precision", nullable = false)
    private double citationPrecision;

    @Column(name = "grounded_rate", nullable = false)
    private double groundedRate;

    @Column(name = "gate_passed", nullable = false)
    private boolean gatePassed;

    /** Full report JSON as returned to the portal (clipped). */
    @Type(type = "text")
    @Column(name = "report_json")
    private String reportJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
