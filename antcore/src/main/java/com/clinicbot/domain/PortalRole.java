package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import lombok.AccessLevel;
import javax.persistence.*;

/** A named set of pages for one company. Owner always keeps every page. */
@Entity
@Table(name = "portal_role", uniqueConstraints = {
        @UniqueConstraint(name = "uk_portal_role_tenant_code", columnNames = {"tenant_id", "code"})
})
@Getter
@Setter
public class PortalRole {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(nullable = false, length = 64)
    private String code;

    @Column(nullable = false, length = 128)
    private String name;

    /** Null on rows created before this column means the role still grants its pages. */
    @Column(name = "active")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean active;

    /** Null on rows created before this column means the permission set still grants its pages. */
    @Column(name = "permissions_active")
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean permissionsActive;

    public boolean isActive() { return active == null || active.booleanValue(); }
    public void setActive(boolean active) { this.active = Boolean.valueOf(active); }
    public boolean isPermissionsActive() { return permissionsActive == null || permissionsActive.booleanValue(); }
    public void setPermissionsActive(boolean permissionsActive) { this.permissionsActive = Boolean.valueOf(permissionsActive); }
}
