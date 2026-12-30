package com.clinicbot.repository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.sql.Types;
import java.util.Collections;
import java.util.List;

/**
 * JDBC access for the unmapped embedding vector(1536) column.
 * Similarity is 1 minus pgvector cosine distance ({@code <=>}).
 * The HNSW index uses {@code vector_cosine_ops}, which is this operator.
 * Both reads filter {@code tenant_id} so another company's rows are not returned.
 */
@Repository
public class PgVectorSql {

    public static final int DIMENSIONS = 1536;

    /** Nearest knowledge rows for one tenant. The second bind is tenant_id. */
    static final String NEAREST_CHUNKS_SQL =
            "SELECT content, (embedding <=> CAST(? AS vector)) AS distance "
                    + "FROM knowledge_chunk "
                    + "WHERE tenant_id = ? AND embedding IS NOT NULL AND superseded_at IS NULL "
                    + "ORDER BY embedding <=> CAST(? AS vector) "
                    + "LIMIT ?";

    /**
     * Nearest knowledge rows for one branch: that branch's chunks plus
     * company-wide chunks (branch_id IS NULL). Binds: vector, tenant_id,
     * branch_id, vector, limit.
     */
    static final String NEAREST_CHUNKS_BRANCH_SQL =
            "SELECT content, (embedding <=> CAST(? AS vector)) AS distance "
                    + "FROM knowledge_chunk "
                    + "WHERE tenant_id = ? AND superseded_at IS NULL AND (branch_id IS NULL OR branch_id = ?) "
                    + "AND embedding IS NOT NULL "
                    + "ORDER BY embedding <=> CAST(? AS vector) "
                    + "LIMIT ?";

    /** Nearest cache rows for one tenant. The second bind is tenant_id. */
    static final String NEAREST_CACHE_SQL =
            "SELECT id, (embedding <=> CAST(? AS vector)) AS distance "
                    + "FROM qa_cache "
                    + "WHERE tenant_id = ? AND embedding IS NOT NULL "
                    + "ORDER BY embedding <=> CAST(? AS vector) "
                    + "LIMIT ?";

    private static final Logger log = LoggerFactory.getLogger(PgVectorSql.class);

    private final JdbcTemplate jdbcTemplate;
    /** Null until the first lookup. False when this server has no such setting. */
    private volatile Boolean iterativeScan;
    private volatile boolean writeFailureLogged;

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
        preferIterativeScan();
        int bounded = bound(limit);
        return jdbcTemplate.query(
                NEAREST_CHUNKS_SQL,
                new Object[]{literal, tenantId, literal, Integer.valueOf(bounded)},
                new int[]{Types.VARCHAR, Types.BIGINT, Types.VARCHAR, Types.INTEGER},
                new RowMapper<ChunkHit>() {
                    @Override
                    public ChunkHit mapRow(ResultSet rs, int rowNum) throws SQLException {
                        return new ChunkHit(rs.getString("content"), similarity(rs));
                    }
                });
    }

    /**
     * Branch pre-filtered nearest chunks. A null branch keeps the original
     * tenant-wide search, so callers without branch context are unchanged.
     */
    public List<ChunkHit> nearestChunks(Long tenantId, Long branchId, float[] vector, int limit) {
        if (branchId == null) {
            return nearestChunks(tenantId, vector, limit);
        }
        String literal = toLiteral(vector);
        if (literal == null || tenantId == null) {
            return Collections.emptyList();
        }
        preferIterativeScan();
        int bounded = bound(limit);
        return jdbcTemplate.query(
                NEAREST_CHUNKS_BRANCH_SQL,
                new Object[]{literal, tenantId, branchId, literal, Integer.valueOf(bounded)},
                new int[]{Types.VARCHAR, Types.BIGINT, Types.BIGINT, Types.VARCHAR, Types.INTEGER},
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
        preferIterativeScan();
        int bounded = bound(limit);
        return jdbcTemplate.query(
                NEAREST_CACHE_SQL,
                new Object[]{literal, tenantId, literal, Integer.valueOf(bounded)},
                new int[]{Types.VARCHAR, Types.BIGINT, Types.VARCHAR, Types.INTEGER},
                new RowMapper<CacheHit>() {
                    @Override
                    public CacheHit mapRow(ResultSet rs, int rowNum) throws SQLException {
                        return new CacheHit(Long.valueOf(rs.getLong("id")), similarity(rs));
                    }
                });
    }

    /**
     * Keeps scanning the HNSW index until LIMIT rows match {@code tenant_id}.
     * Without this, a global nearest-20 can be filtered down to another company's
     * neighbors and return too few of this tenant's rows. No-op when the setting
     * does not exist. Failure does not abort the caller's transaction.
     */
    private void preferIterativeScan() {
        if (Boolean.FALSE.equals(iterativeScan)) {
            return;
        }
        try {
            jdbcTemplate.execute(new ConnectionCallback<Void>() {
                @Override
                public Void doInConnection(Connection con) throws SQLException {
                    if (iterativeScan == null) {
                        iterativeScan = Boolean.valueOf(settingExists(con, "hnsw.iterative_scan"));
                    }
                    if (!Boolean.TRUE.equals(iterativeScan)) {
                        return null;
                    }
                    Savepoint savepoint = openSavepoint(con, "hnsw_iterative_scan");
                    Statement st = con.createStatement();
                    try {
                        st.execute("SET LOCAL hnsw.iterative_scan = strict_order");
                        releaseQuietly(con, savepoint);
                    } catch (SQLException ex) {
                        rollbackQuietly(con, savepoint);
                    } finally {
                        st.close();
                    }
                    return null;
                }
            });
        } catch (DataAccessException ex) {
            // The nearest-20 query still runs and still filters by tenant_id.
        }
    }

    private void write(final String sql, final Long id, float[] vector) {
        final String literal = toLiteral(vector);
        if (literal == null || id == null) {
            return;
        }
        try {
            jdbcTemplate.execute(new ConnectionCallback<Void>() {
                @Override
                public Void doInConnection(Connection con) throws SQLException {
                    Savepoint savepoint = openSavepoint(con, "pgvector_embedding");
                    PreparedStatement ps = con.prepareStatement(sql);
                    try {
                        ps.setString(1, literal);
                        ps.setLong(2, id.longValue());
                        ps.executeUpdate();
                        releaseQuietly(con, savepoint);
                    } catch (SQLException ex) {
                        rollbackQuietly(con, savepoint);
                        logWriteOnce(ex);
                    } finally {
                        ps.close();
                    }
                    return null;
                }
            });
        } catch (DataAccessException ex) {
            logWriteOnce(ex);
        }
    }

    private void logWriteOnce(Exception ex) {
        if (writeFailureLogged) {
            return;
        }
        writeFailureLogged = true;
        String message = ex.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = ex.getClass().getSimpleName();
        }
        int line = message.indexOf('\n');
        if (line >= 0) {
            message = message.substring(0, line);
        }
        log.warn("embedding vector column was not updated; embedding_json is unchanged: {}", message);
    }

    private static Savepoint openSavepoint(Connection con, String name) {
        try {
            if (con.getAutoCommit()) {
                return null;
            }
            return con.setSavepoint(name);
        } catch (SQLException ex) {
            return null;
        }
    }

    private static void releaseQuietly(Connection con, Savepoint savepoint) {
        if (savepoint == null) {
            return;
        }
        try {
            con.releaseSavepoint(savepoint);
        } catch (SQLException ignored) {
            // The update already succeeded. Releasing the savepoint is optional.
        }
    }

    private static void rollbackQuietly(Connection con, Savepoint savepoint) {
        if (savepoint == null) {
            return;
        }
        try {
            con.rollback(savepoint);
        } catch (SQLException ignored) {
            // The caller still has embedding_json. A later commit may fail if this connection is aborted.
        }
    }

    private static boolean settingExists(Connection con, String name) throws SQLException {
        PreparedStatement ps = con.prepareStatement("SELECT 1 FROM pg_settings WHERE name = ?");
        try {
            ps.setString(1, name);
            ResultSet rs = ps.executeQuery();
            try {
                return rs.next();
            } finally {
                rs.close();
            }
        } finally {
            ps.close();
        }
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

    /** pgvector text literal. Null when length is not 1536, so mock 32-float vectors stay on JSON. Do not log the result. */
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
