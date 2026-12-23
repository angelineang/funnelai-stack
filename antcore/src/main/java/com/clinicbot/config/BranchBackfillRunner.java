package com.clinicbot.config;

import com.clinicbot.domain.Branch;
import com.clinicbot.domain.Tenant;
import com.clinicbot.repository.TenantRepository;
import com.clinicbot.service.BranchService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Existing single-branch tenants land in a default HQ branch; nothing breaks. */
@Component
public class BranchBackfillRunner implements ApplicationRunner {
    private final TenantRepository tenants;
    private final BranchService branches;
    private final JdbcTemplate jdbc;

    public BranchBackfillRunner(TenantRepository tenants, BranchService branches, JdbcTemplate jdbc) {
        this.tenants = tenants; this.branches = branches; this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        for (Tenant tenant : tenants.findAll()) {
            try {
                Branch def = branches.ensureDefault(tenant);
                String[] tables = {"booking_request", "chat_log", "customer_payment", "lead", "funnel_event", "booking_resource"};
                for (String table : tables) {
                    try {
                        jdbc.update("update " + table + " set branch_id = ? where tenant_id = ? and branch_id is null",
                                def.getId(), tenant.getId());
                    } catch (Exception ignored) {
                        // Table/column may not exist yet on a fresh install; Hibernate creates it next boot.
                    }
                }
            } catch (Exception ignored) {
                // Never block startup on branch backfill.
            }
        }
    }
}
