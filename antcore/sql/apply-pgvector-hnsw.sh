#!/bin/sh
# Run on the deploy host from any directory while the Postgres container is up.
# Uses that container's own POSTGRES_USER. Does not read a password.
# Creates the vector extension, embedding vector(1536) columns, and HNSW indexes.
# Safe to repeat. The app runs the same script again on startup.
set -eu
cd "$(dirname "$0")/../.."

i=0
while [ "$i" -lt 6 ]; do
  tables=$(docker compose exec -T postgres sh -c "psql -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -tAc \"SELECT COALESCE(to_regclass('public.knowledge_chunk')::text, '') || ',' || COALESCE(to_regclass('public.qa_cache')::text, '')\"")
  if echo "$tables" | grep -q 'knowledge_chunk,qa_cache'; then
    docker compose exec -T postgres sh -c "psql -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -v ON_ERROR_STOP=1" < antcore/src/main/resources/db/pgvector-hnsw.sql
    exit 0
  fi
  i=$((i + 1))
  sleep 5
done

echo "knowledge_chunk or qa_cache is not ready. pgvector indexes were not created." >&2
exit 1
