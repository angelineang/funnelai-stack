package com.clinicbot.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Widens {@code chat_log.external_id} / {@code outbound_external_id} to
 * varchar(512). They were created at varchar(128), and Hibernate
 * {@code ddl-auto: update} does not widen existing columns. Meta message
 * ids are opaque and can exceed 128 characters; the insert then fails with
 * a DataException and the whole Instagram DM conversation imports nothing
 * (Nuvo tester DM, 2027-01-01). Idempotent: only shorter varchars widen.
 */
@Component
@Order(0)
public class ChatLogExternalIdWidthSchemaRunner implements CommandLineRunner {

    private static final Logger log =
            LoggerFactory.getLogger(ChatLogExternalIdWidthSchemaRunner.class);

    static final int WIDTH = 512;
    static final String[] COLUMNS = {"external_id", "outbound_external_id"};

    private final JdbcTemplate jdbcTemplate;

    public ChatLogExternalIdWidthSchemaRunner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        for (String column : COLUMNS) {
            try {
                Integer length = jdbcTemplate.queryForObject(
                        "SELECT character_maximum_length FROM information_schema.columns "
                                + "WHERE table_schema = 'public' AND table_name = 'chat_log' "
                                + "AND column_name = '" + column + "'",
                        Integer.class);
                if (!needsWiden(length)) {
                    continue;
                }
                jdbcTemplate.execute("ALTER TABLE chat_log ALTER COLUMN " + column
                        + " TYPE varchar(" + WIDTH + ")");
                log.info("chat_log.{} widened to varchar({})", column, Integer.valueOf(WIDTH));
            } catch (DataAccessException ex) {
                log.warn("chat_log.{} was not widened: {}", column, rootMessage(ex));
            }
        }
    }

    /** A missing length (text, or no row) is left alone. Only a shorter varchar is widened. */
    static boolean needsWiden(Integer length) {
        return length != null && length.intValue() < WIDTH;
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
