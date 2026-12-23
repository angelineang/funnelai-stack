package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "funnel_event", indexes = {
        @Index(name = "idx_funnel_tenant_step", columnList = "tenant_id,step"),
        @Index(name = "idx_funnel_wa", columnList = "tenant_id,wa_user")
})
@Getter
@Setter
public class FunnelEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;
    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "wa_user", length = 64)
    private String waUser;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private FunnelStep step;

    @Column(name = "utm_source", length = 64)
    private String utmSource;

    @Column(name = "utm_campaign", length = 128)
    private String utmCampaign;

    @Column(name = "treatment", length = 128)
    private String treatment;

    @Column(length = 8)
    private String locale = "en";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

}
