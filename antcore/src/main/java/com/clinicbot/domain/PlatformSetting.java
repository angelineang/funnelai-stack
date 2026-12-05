package com.clinicbot.domain;

import org.springframework.data.domain.Persistable;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.PostLoad;
import javax.persistence.PostPersist;
import javax.persistence.Table;
import javax.persistence.Transient;

/** One row for the whole platform. Login kick-out lives here, not in application config. */
@Entity
@Table(name = "platform_setting")
public class PlatformSetting implements Persistable<Long> {

    public static final long ROW_ID = 1L;

    @Id
    private Long id = Long.valueOf(ROW_ID);

    @Column(name = "idle_minutes", nullable = false)
    private int idleMinutes = 10;

    @Transient
    private boolean isNew = true;

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    private void saved() {
        this.isNew = false;
    }

    public int getIdleMinutes() {
        return idleMinutes;
    }

    public void setIdleMinutes(int idleMinutes) {
        this.idleMinutes = idleMinutes;
    }

    /** JSON blob for routing rule preference overrides. Null means use code defaults. */
    @Column(name = "routing_rule_prefs", columnDefinition = "TEXT")
    private String routingRulePrefs;

    /** JSON blob for per-industry model preference overrides. Null means use code defaults. */
    @Column(name = "routing_industry_prefs", columnDefinition = "TEXT")
    private String routingIndustryPrefs;

    /** JSON array of stage names. Null means Photo, Chinese, then Industry. */
    @Column(name = "routing_stage_order", columnDefinition = "TEXT")
    private String routingStageOrder;

    public String getRoutingRulePrefs() {
        return routingRulePrefs;
    }

    public void setRoutingRulePrefs(String routingRulePrefs) {
        this.routingRulePrefs = routingRulePrefs;
    }

    public String getRoutingIndustryPrefs() {
        return routingIndustryPrefs;
    }

    public void setRoutingIndustryPrefs(String routingIndustryPrefs) {
        this.routingIndustryPrefs = routingIndustryPrefs;
    }

    public String getRoutingStageOrder() {
        return routingStageOrder;
    }

    public void setRoutingStageOrder(String routingStageOrder) {
        this.routingStageOrder = routingStageOrder;
    }
}
