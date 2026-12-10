package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import javax.persistence.*;

/** Roles assigned to one signed-in user. A user may hold more than one. */
@Entity
@Table(name = "portal_user_role", uniqueConstraints = {
        @UniqueConstraint(name = "uk_user_role", columnNames = {"user_id", "role_id"})
})
@Getter
@Setter
public class PortalUserRole {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "role_id", nullable = false)
    private Long roleId;

}
