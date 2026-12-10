package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import javax.persistence.*;

/**
 * Optional page grant or block for one user.
 * This wins over the user's roles. No row means the roles decide.
 */
@Entity
@Table(name = "portal_user_permission", uniqueConstraints = {
        @UniqueConstraint(name = "uk_user_permission", columnNames = {"user_id", "permission_id"})
})
@Getter
@Setter
public class PortalUserPermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "permission_id", nullable = false)
    private Long permissionId;

    @Column(nullable = false)
    private boolean allowed = true;

}
