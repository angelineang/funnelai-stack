package com.clinicbot.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Widens every wa_user column to varchar(191): a WhatsApp BSUID identity
 * (username customers) can exceed the original varchar(64). Hibernate
 * ddl-auto update does not widen existing columns. Idempotent.
 */
@Component
@Order(0)
public class WaUserWidthSchemaRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(WaUserWidthSchemaRunner.class);
    static final int WIDTH = 191;

    private final JdbcTemplate jdbcTemplate;

    public WaUserWidthSchemaRunner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        try {
            List<Map<String, Object>> columns = jdbcTemplate.queryForList(
                    "SELECT table_name, character_maximum_length FROM information_schema.columns "
                            + "WHERE table_schema = 'public' AND column_name = 'wa_user'");
            for (Map<String, Object> column : columns) {
                Object length = column.get("character_maximum_length");
                String table = String.valueOf(column.get("table_name"));
                if (length instanceof Number && ((Number) length).intValue() < WIDTH
                        && table.matches("[a-z0-9_]+")) {
                    jdbcTemplate.execute("ALTER TABLE " + table
                            + " ALTER COLUMN wa_user TYPE varchar(" + WIDTH + ")");
                    log.info("{}.wa_user widened to varchar({})", table, Integer.valueOf(WIDTH));
                }
            }
        } catch (DataAccessException ex) {
            log.warn("wa_user columns were not widened: {}", ex.getMostSpecificCause().getMessage());
        }
    }
}
