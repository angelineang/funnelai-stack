package com.clinicbot.domain;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import java.time.Instant;

/**
 * Staff-to-branch assignment. A staff user with at least one assignment sees
 * only those branches; a staff user with none keeps legacy company-wide
 * access so existing single-branch companies break nothing. Owner/admin and
 * superuser always see every branch of the company.
 */
@Entity
@Table(name = "portal_user_branch",
        uniqueConstraints = @UniqueConstraint(name = "uq_user_branch", columnNames = {"user_id", "branch_id"}),
        indexes = {@Index(name = "idx_user_branch_user", columnList = "user_id"),
                @Index(name = "idx_user_branch_tenant", columnList = "tenant_id")})
@Getter
@Setter
public class PortalUserBranch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "branch_id", nullable = false)
    private Long branchId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
