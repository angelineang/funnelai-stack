package com.clinicbot.repository;

import com.clinicbot.config.PgVectorSchemaRunner;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PgVectorSchemaTest {

    @Test
    void mockLengthStaysJsonAndRealLengthBuildsAVectorLiteral() {
        assertNull(PgVectorSql.toLiteral(new float[32]));
        assertNull(PgVectorSql.toLiteral(null));

        float[] real = new float[PgVectorSql.DIMENSIONS];
        real[0] = 0.25f;
        real[1] = -1.5f;
        String literal = PgVectorSql.toLiteral(real);
        assertTrue(literal.startsWith("[0.25,-1.5,"));
        assertTrue(literal.endsWith("]"));
        assertEquals(PgVectorSql.DIMENSIONS - 1, literal.length() - literal.replace(",", "").length());
    }

    @Test
    void nearestQueriesFilterByTenantAndDoNotReadEmbeddingJson() {
        assertTrue(PgVectorSql.NEAREST_CHUNKS_SQL.contains("WHERE tenant_id = ? AND embedding IS NOT NULL"));
        assertTrue(PgVectorSql.NEAREST_CHUNKS_SQL.contains("ORDER BY embedding <=> CAST(? AS vector)"));
        assertTrue(PgVectorSql.NEAREST_CHUNKS_SQL.contains("LIMIT ?"));
        assertTrue(PgVectorSql.NEAREST_CHUNKS_SQL.contains("FROM knowledge_chunk"));
        assertTrue(!PgVectorSql.NEAREST_CHUNKS_SQL.contains("embedding_json"));

        assertTrue(PgVectorSql.NEAREST_CACHE_SQL.contains("WHERE tenant_id = ? AND embedding IS NOT NULL"));
        assertTrue(PgVectorSql.NEAREST_CACHE_SQL.contains("ORDER BY embedding <=> CAST(? AS vector)"));
        assertTrue(PgVectorSql.NEAREST_CACHE_SQL.contains("LIMIT ?"));
        assertTrue(PgVectorSql.NEAREST_CACHE_SQL.contains("FROM qa_cache"));
        assertTrue(!PgVectorSql.NEAREST_CACHE_SQL.contains("embedding_json"));
    }

    @Test
    void scriptCreatesExtensionColumnsAndHnswIndexesWithoutSplittingTheBackfill() throws Exception {
        InputStream in = PgVectorSchemaTest.class.getResourceAsStream("/db/pgvector-hnsw.sql");
        assertTrue(in != null);
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[4096];
        int n;
        while ((n = in.read(tmp)) >= 0) {
            buf.write(tmp, 0, n);
        }
        in.close();
        String script = new String(buf.toByteArray(), StandardCharsets.UTF_8);
        List<String> steps = PgVectorSchemaRunner.statements(script);

        assertEquals(6, steps.size());
        assertTrue(steps.get(0).contains("CREATE EXTENSION IF NOT EXISTS vector"));
        assertTrue(steps.get(1).contains("ALTER TABLE knowledge_chunk ADD COLUMN IF NOT EXISTS embedding vector(1536)"));
        assertTrue(steps.get(2).contains("ALTER TABLE qa_cache ADD COLUMN IF NOT EXISTS embedding vector(1536)"));
        assertTrue(steps.get(3).contains("CREATE INDEX IF NOT EXISTS idx_knowledge_chunk_embedding_hnsw"));
        assertTrue(steps.get(3).contains("USING hnsw (embedding vector_cosine_ops)"));
        assertTrue(steps.get(4).contains("CREATE INDEX IF NOT EXISTS idx_qa_cache_embedding_hnsw"));
        assertTrue(steps.get(4).contains("ON qa_cache"));
        assertTrue(steps.get(4).contains("USING hnsw (embedding vector_cosine_ops)"));

        String backfill = steps.get(5);
        assertTrue(backfill.contains("DO $$"));
        assertTrue(backfill.contains("jsonb_array_length"));
        assertTrue(backfill.contains("dims = 1536"));
        assertTrue(backfill.contains("UPDATE knowledge_chunk"));
        assertTrue(backfill.contains("UPDATE qa_cache"));
        assertTrue(backfill.indexOf(';') > 0);
        assertTrue(backfill.endsWith("END $$"));
    }
}
