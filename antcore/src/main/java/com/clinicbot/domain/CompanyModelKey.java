package com.clinicbot.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.hibernate.annotations.Type;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;
import javax.persistence.UniqueConstraint;

/**
 * One model account key for one company.
 * The value stays on this row and is never written to logs or API responses.
 */
@Entity
@Table(name = "company_model_key", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"tenant_id", "provider"})
})
public class CompanyModelKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 32)
    private String provider;

    /** Company model key. Do not log this value. */
    @JsonIgnore
    @Type(type = "text")
    @Column(name = "api_key", nullable = false)
    private String apiKey;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    @JsonIgnore
    public String getApiKey() { return apiKey; }

    @JsonIgnore
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
}
