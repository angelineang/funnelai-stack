package com.clinicbot.domain;

import org.hibernate.annotations.Type;

import javax.persistence.*;

@Entity
@Table(name = "marketplace_listing", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"tenant_id", "code"})
})
public class MarketplaceListing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 64)
    private String code;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false, length = 128)
    private String role;

    @Column(nullable = false, length = 8)
    private String rating;

    @Column(name = "price_per_hour_rm", nullable = false)
    private int pricePerHourRm;

    @Type(type = "text")
    @Column(nullable = false)
    private String skills;

    @Type(type = "text")
    @Column
    private String languages;

    @Column(nullable = false)
    private boolean available = true;

    /** sample marks a client-mock listing, not a live verified person. */
    @Column(nullable = false, length = 16)
    private String source = "sample";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getRating() { return rating; }
    public void setRating(String rating) { this.rating = rating; }
    public int getPricePerHourRm() { return pricePerHourRm; }
    public void setPricePerHourRm(int pricePerHourRm) { this.pricePerHourRm = pricePerHourRm; }
    public String getSkills() { return skills; }
    public void setSkills(String skills) { this.skills = skills; }
    public String getLanguages() { return languages; }
    public void setLanguages(String languages) { this.languages = languages; }
    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
}
