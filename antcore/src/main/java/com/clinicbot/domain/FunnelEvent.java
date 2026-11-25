package com.clinicbot.domain;

import javax.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "funnel_event", indexes = {
        @Index(name = "idx_funnel_tenant_step", columnList = "tenant_id,step"),
        @Index(name = "idx_funnel_wa", columnList = "tenant_id,wa_user")
})
public class FunnelEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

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

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getWaUser() { return waUser; }
    public void setWaUser(String waUser) { this.waUser = waUser; }
    public FunnelStep getStep() { return step; }
    public void setStep(FunnelStep step) { this.step = step; }
    public String getUtmSource() { return utmSource; }
    public void setUtmSource(String utmSource) { this.utmSource = utmSource; }
    public String getUtmCampaign() { return utmCampaign; }
    public void setUtmCampaign(String utmCampaign) { this.utmCampaign = utmCampaign; }
    public String getTreatment() { return treatment; }
    public void setTreatment(String treatment) { this.treatment = treatment; }
    public String getLocale() { return locale; }
    public void setLocale(String locale) { this.locale = locale; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
