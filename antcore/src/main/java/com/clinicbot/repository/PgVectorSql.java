package com.clinicbot.repository;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Collections;
import java.util.List;

/**
 * JDBC access for the unmapped embedding vector(1536) column.
 * Similarity is 1 minus pgvector cosine distance ({@code <=>}).
 */
@Repository
public class PgVectorSql {

    public static final int DIMENSIONS = 1536;

    private final JdbcTemplate jdbcTemplate;

    public PgVectorSql(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void writeChunkEmbedding(Long id, float[] vector) {
        write("UPDATE knowledge_chunk SET embedding = CAST(? AS vector) WHERE id = ?", id, vector);
    }

    public void writeCacheEmbedding(Long id, float[] vector) {
        write("UPDATE qa_cache SET embedding = CAST(? AS vector) WHERE id = ?", id, vector);
    }

    public boolean hasChunkVectors(Long tenantId, float[] vector) {
        return indexedCount(tenantId, vector,
                "SELECT COUNT(*) FROM knowledge_chunk WHERE tenant_id = ? AND embedding IS NOT NULL") > 0;
    }

    public boolean hasCacheVectors(Long tenantId, float[] vector) {
        return indexedCount(tenantId, vector,
                "SELECT COUNT(*) FROM qa_cache WHERE tenant_id = ? AND embedding IS NOT NULL") > 0;
    }

    public List<ChunkHit> nearestChunks(Long tenantId, float[] vector, int limit) {
        String literal = toLiteral(vector);
        if (literal == null || tenantId == null) {
            return Collections.emptyList();
        }
        int bounded = bound(limit);
        return jdbcTemplate.query(
                "SELECT content, (embedding <=> CAST(? AS vector)) AS distance "
                        + "FROM knowledge_chunk "
                        + "WHERE tenant_id = ? AND embedding IS NOT NULL "
                        + "ORDER BY embedding <=> CAST(? AS vector) "
                        + "LIMIT ?",
                new Object[]{literal, tenantId, literal, Integer.valueOf(bounded)},
                new int[]{Types.VARCHAR, Types.BIGINT, Types.VARCHAR, Types.INTEGER},
                new RowMapper<ChunkHit>() {
                    @Override
                    public ChunkHit mapRow(ResultSet rs, int rowNum) throws SQLException {
                        return new ChunkHit(rs.getString("content"), similarity(rs));
                    }
                });
    }

    public List<CacheHit> nearestCache(Long tenantId, float[] vector, int limit) {
        String literal = toLiteral(vector);
        if (literal == null || tenantId == null) {
            return Collections.emptyList();
        }
        int bounded = bound(limit);
        return jdbcTemplate.query(
                "SELECT id, (embedding <=> CAST(? AS vector)) AS distance "
                        + "FROM qa_cache "
                        + "WHERE tenant_id = ? AND embedding IS NOT NULL "
                        + "ORDER BY embedding <=> CAST(? AS vector) "
                        + "LIMIT ?",
                new Object[]{literal, tenantId, literal, Integer.valueOf(bounded)},
                new int[]{Types.VARCHAR, Types.BIGINT, Types.VARCHAR, Types.INTEGER},
                new RowMapper<CacheHit>() {
                    @Override
                    public CacheHit mapRow(ResultSet rs, int rowNum) throws SQLException {
                        return new CacheHit(Long.valueOf(rs.getLong("id")), similarity(rs));
                    }
                });
    }

    private void write(String sql, Long id, float[] vector) {
        String literal = toLiteral(vector);
        if (literal == null || id == null) {
            return;
        }
        jdbcTemplate.update(sql,
                new Object[]{literal, id},
                new int[]{Types.VARCHAR, Types.BIGINT});
    }

    private int indexedCount(Long tenantId, float[] vector, String sql) {
        if (tenantId == null || toLiteral(vector) == null) {
            return 0;
        }
        try {
            Long count = jdbcTemplate.queryForObject(sql, Long.class, tenantId);
            if (count == null) {
                return 0;
            }
            return count.intValue();
        } catch (DataAccessException ex) {
            return 0;
        }
    }

    private static int bound(int limit) {
        if (limit < 1) {
            return 1;
        }
        if (limit > 100) {
            return 100;
        }
        return limit;
    }

    private static double similarity(ResultSet rs) throws SQLException {
        double distance = rs.getDouble("distance");
        if (rs.wasNull()) {
            return -1.0d;
        }
        return 1.0d - distance;
    }

    /** pgvector text literal. Null when length is not 1536. Do not log the result. */
    static String toLiteral(float[] vector) {
        if (vector == null || vector.length != DIMENSIONS) {
            return null;
        }
        StringBuilder sb = new StringBuilder(vector.length * 8 + 2);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            float value = vector[i];
            if (Float.isNaN(value) || Float.isInfinite(value)) {
                return null;
            }
            if (i > 0) {
                sb.append(',');
            }
            sb.append(Float.toString(value));
        }
        sb.append(']');
        return sb.toString();
    }

    public static final class ChunkHit {
        private final String content;
        private final double similarity;

        public ChunkHit(String content, double similarity) {
            this.content = content;
            this.similarity = similarity;
        }

        public String getContent() {
            return content;
        }

        public double getSimilarity() {
            return similarity;
        }
    }

    public static final class CacheHit {
        private final Long id;
        private final double similarity;

        public CacheHit(Long id, double similarity) {
            this.id = id;
            this.similarity = similarity;
        }

        public Long getId() {
            return id;
        }

        public double getSimilarity() {
            return similarity;
        }
    }
}
