package com.clinicbot.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Widens {@code chatbot_agent.personality} so several style ids can be stored.
 * The column was created at varchar(32), and Hibernate {@code ddl-auto: update}
 * does not change that.
 */
@Component
@Order(0)
public class ChatbotPersonalitySchemaRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(ChatbotPersonalitySchemaRunner.class);

    static final int PERSONALITY_WIDTH = 128;

    static final String LENGTH_SQL =
            "SELECT character_maximum_length FROM information_schema.columns "
                    + "WHERE table_schema = 'public' AND table_name = 'chatbot_agent' "
                    + "AND column_name = 'personality'";

    static final String WIDEN_SQL =
            "ALTER TABLE chatbot_agent ALTER COLUMN personality TYPE varchar(" + PERSONALITY_WIDTH + ")";

    private final JdbcTemplate jdbcTemplate;

    public ChatbotPersonalitySchemaRunner(JdbcTemplate jdbcTemplate) {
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
            log.info("chatbot_agent.personality widened to varchar({})", Integer.valueOf(PERSONALITY_WIDTH));
        } catch (DataAccessException ex) {
            log.warn("chatbot_agent.personality was not widened: {}", rootMessage(ex));
        }
    }

    /** A missing length (text, or no row) is left alone. Only a shorter varchar is widened. */
    static boolean needsWiden(Integer length) {
        return length != null && length.intValue() < PERSONALITY_WIDTH;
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
