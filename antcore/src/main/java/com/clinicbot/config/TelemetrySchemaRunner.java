package com.clinicbot.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Widens {@code telemetry_log.action} to varchar(128). The table was created at
 * varchar(64), and Hibernate {@code ddl-auto: update} does not change that.
 * A Graph comment path is longer than 64 characters, so the log insert failed.
 */
@Component
@Order(0)
public class TelemetrySchemaRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(TelemetrySchemaRunner.class);

    static final int ACTION_WIDTH = 128;

    static final String LENGTH_SQL =
            "SELECT character_maximum_length FROM information_schema.columns "
                    + "WHERE table_schema = 'public' AND table_name = 'telemetry_log' "
                    + "AND column_name = 'action'";

    static final String WIDEN_SQL =
            "ALTER TABLE telemetry_log ALTER COLUMN action TYPE varchar(" + ACTION_WIDTH + ")";

    private final JdbcTemplate jdbcTemplate;

    public TelemetrySchemaRunner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        try {
            Integer length = jdbcTemplate.queryForObject(LENGTH_SQL, Integer.class);
            if (!needsWiden(length)) {
                return;
            }
            jdbcTemplate.execute(WIDEN_SQL);
            log.info("telemetry_log.action widened to varchar({})", Integer.valueOf(ACTION_WIDTH));
        } catch (DataAccessException ex) {
            log.warn("telemetry_log.action was not widened: {}", rootMessage(ex));
        }
    }

    /** A missing length (text, or no row) is left alone. Only a shorter varchar is widened. */
    static boolean needsWiden(Integer length) {
        return length != null && length.intValue() < ACTION_WIDTH;
    }

    private static String rootMessage(DataAccessException ex) {
        Throwable cause = ex.getMostSpecificCause();
        String message = cause == null ? null : cause.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return ex.getClass().getSimpleName();
        }
        int line = message.indexOf('\n');
        return line < 0 ? message : message.substring(0, line);
    }
}
