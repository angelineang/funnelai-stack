package com.clinicbot.domain;

import javax.persistence.*;

/** One portal page. The same list is shared by every company. */
@Entity
@Table(name = "portal_permission")
public class PortalPermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String code;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
}
