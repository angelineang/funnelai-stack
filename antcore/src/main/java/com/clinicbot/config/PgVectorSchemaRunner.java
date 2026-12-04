package com.clinicbot.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Creates the pgvector extension, {@code embedding vector(1536)} columns, and
 * HNSW indexes before demo data is seeded. Idempotent. If this Postgres has no
 * vector type, the failure is logged and search stays on embedding JSON.
 */
@Component
@Order(0)
public class PgVectorSchemaRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(PgVectorSchemaRunner.class);

    private final JdbcTemplate jdbcTemplate;

    public PgVectorSchemaRunner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(String... args) {
        String script = readScript();
        if (script == null) {
            log.warn("pgvector HNSW script is missing from the classpath");
            return;
        }
        List<String> steps = statements(script);
        boolean skipped = false;
        for (int i = 0; i < steps.size(); i++) {
            String sql = steps.get(i);
            try {
                jdbcTemplate.execute(sql);
            } catch (DataAccessException ex) {
                skipped = true;
                log.warn("pgvector setup step skipped ({}): {}", label(sql), rootMessage(ex));
                if (isExtension(sql)) {
                    return;
                }
            }
        }
        if (skipped) {
            log.warn("pgvector setup finished with a skipped step; embedding_json search remains the fallback");
            return;
        }
        log.info("pgvector embedding columns and HNSW indexes are ready");
    }

    /**
     * Splits on semicolons that are outside quotes and dollar-quotes.
     * A {@code DO $$ ... $$} body keeps its own semicolons.
     */
    public static List<String> statements(String script) {
        List<String> out = new ArrayList<String>();
        if (script == null || script.isEmpty()) {
            return out;
        }
        StringBuilder current = new StringBuilder();
        boolean dollar = false;
        boolean quote = false;
        for (int i = 0; i < script.length(); i++) {
            char c = script.charAt(i);
            if (!dollar && c == '\'') {
                if (quote && i + 1 < script.length() && script.charAt(i + 1) == '\'') {
                    current.append("''");
                    i++;
                    continue;
                }
                quote = !quote;
                current.append(c);
                continue;
            }
            if (!quote && c == '$' && i + 1 < script.length() && script.charAt(i + 1) == '$') {
                dollar = !dollar;
                current.append("$$");
                i++;
                continue;
            }
            if (!dollar && !quote && c == ';') {
                addStatement(out, current);
                continue;
            }
            current.append(c);
        }
        addStatement(out, current);
        return out;
    }

    private static void addStatement(List<String> out, StringBuilder current) {
        String sql = current.toString().trim();
        current.setLength(0);
        if (!sql.isEmpty()) {
            out.add(sql);
        }
    }

    private static boolean isExtension(String sql) {
        return sql.toLowerCase().contains("create extension");
    }

    private static String label(String sql) {
        String trimmed = sql.trim();
        int line = trimmed.indexOf('\n');
        String first = line < 0 ? trimmed : trimmed.substring(0, line);
        if (first.length() > 72) {
            return first.substring(0, 72);
        }
        return first;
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

    private static String readScript() {
        InputStream in = PgVectorSchemaRunner.class.getResourceAsStream("/db/pgvector-hnsw.sql");
        if (in == null) {
            return null;
        }
        try {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[4096];
            int n;
            while ((n = in.read(tmp)) >= 0) {
                buf.write(tmp, 0, n);
            }
            return new String(buf.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            log.warn("pgvector HNSW script could not be read: {}", ex.getMessage());
            return null;
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                // The statements are already buffered, or the read failed above.
            }
        }
    }
}
