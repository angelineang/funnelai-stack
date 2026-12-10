package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;
import javax.persistence.*;

/** Pages a role may open. */
@Entity
@Table(name = "portal_role_permission", uniqueConstraints = {
        @UniqueConstraint(name = "uk_role_permission", columnNames = {"role_id", "permission_id"})
})
@Getter
@Setter
public class PortalRolePermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "role_id", nullable = false)
    private Long roleId;

    @Column(name = "permission_id", nullable = false)
    private Long permissionId;

}
