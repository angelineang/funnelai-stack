-- Idempotent. docker-compose postgres is pgvector/pgvector:pg16, which can CREATE EXTENSION vector.
-- 1536-d embeddings (text-embedding-3-small) are copied into embedding.
-- Shorter vectors, including local mock AI (32 floats), stay in embedding_json only.
-- Safe to run again. Does not drop or rewrite a vector that is already stored.

CREATE EXTENSION IF NOT EXISTS vector;

ALTER TABLE knowledge_chunk ADD COLUMN IF NOT EXISTS embedding vector(1536);

ALTER TABLE qa_cache ADD COLUMN IF NOT EXISTS embedding vector(1536);

CREATE INDEX IF NOT EXISTS idx_knowledge_chunk_embedding_hnsw
    ON knowledge_chunk
    USING hnsw (embedding vector_cosine_ops);

CREATE INDEX IF NOT EXISTS idx_qa_cache_embedding_hnsw
    ON qa_cache
    USING hnsw (embedding vector_cosine_ops);

-- Existing JSON rows of length 1536. One bad value does not stop the others.
DO $$
DECLARE
    rec record;
    dims integer;
BEGIN
    FOR rec IN
        SELECT id, embedding_json
        FROM knowledge_chunk
        WHERE embedding IS NULL
          AND embedding_json IS NOT NULL
    LOOP
        BEGIN
            dims := jsonb_array_length(rec.embedding_json::jsonb);
            IF dims = 1536 THEN
                UPDATE knowledge_chunk
                SET embedding = rec.embedding_json::vector
                WHERE id = rec.id
                  AND embedding IS NULL;
            END IF;
        EXCEPTION
            WHEN OTHERS THEN
                NULL;
        END;
    END LOOP;

    FOR rec IN
        SELECT id, embedding_json
        FROM qa_cache
        WHERE embedding IS NULL
          AND embedding_json IS NOT NULL
    LOOP
        BEGIN
            dims := jsonb_array_length(rec.embedding_json::jsonb);
            IF dims = 1536 THEN
                UPDATE qa_cache
                SET embedding = rec.embedding_json::vector
                WHERE id = rec.id
                  AND embedding IS NULL;
            END IF;
        EXCEPTION
            WHEN OTHERS THEN
                NULL;
        END;
    END LOOP;
END $$;
