package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import javax.persistence.*;

/** One portal page. The same list is shared by every company. */
@Entity
@Table(name = "portal_permission")
@Getter
@Setter
public class PortalPermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String code;

}
