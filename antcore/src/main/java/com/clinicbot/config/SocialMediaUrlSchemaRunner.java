package com.clinicbot.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Widens signed-URL columns to varchar(2048). Facebook/Instagram CDN URLs
 * exceed the original varchar(512); truncating them broke the signature and
 * post thumbnails rendered as broken images. Hibernate ddl-auto update does
 * not widen existing columns. Idempotent.
 */
@Component
@Order(0)
public class SocialMediaUrlSchemaRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SocialMediaUrlSchemaRunner.class);

    static final int URL_WIDTH = 2048;

    private static final String[][] COLUMNS = {
            {"social_post", "media_url"},
            {"social_post", "permalink"},
            {"social_comment", "attachment_url"},
    };

    private final JdbcTemplate jdbcTemplate;

    public SocialMediaUrlSchemaRunner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        for (String[] col : COLUMNS) {
            try {
                Integer length = jdbcTemplate.queryForObject(
                        "SELECT character_maximum_length FROM information_schema.columns "
                                + "WHERE table_schema = 'public' AND table_name = ? AND column_name = ?",
                        Integer.class, col[0], col[1]);
                if (needsWiden(length)) {
                    jdbcTemplate.execute("ALTER TABLE " + col[0] + " ALTER COLUMN " + col[1]
                            + " TYPE varchar(" + URL_WIDTH + ")");
                    log.info("{}.{} widened to varchar({})", col[0], col[1],
                            Integer.valueOf(URL_WIDTH));
                }
            } catch (DataAccessException ex) {
                // Table/column may not exist yet on a fresh DB; Hibernate creates it at 2048.
                log.warn("{}.{} was not widened: {}", col[0], col[1], rootMessage(ex));
            }
        }
    }

    static boolean needsWiden(Integer length) {
        return length != null && length.intValue() < URL_WIDTH;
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
