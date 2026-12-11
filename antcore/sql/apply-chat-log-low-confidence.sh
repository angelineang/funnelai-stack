#!/bin/sh
# Run on the deploy host from any directory while the Postgres container is up.
# Uses that container's own POSTGRES_USER. Does not read a password.
# Adds chat_log.low_confidence with DEFAULT false so Hibernate ddl-auto cannot
# fail on existing rows (boolean NOT NULL with no default).
# Safe to repeat.
set -eu
cd "$(dirname "$0")/../.."

i=0
while [ "$i" -lt 6 ]; do
  if docker compose exec -T postgres sh -c "psql -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -tAc \"SELECT to_regclass('public.chat_log')\"" | grep -q chat_log; then
    docker compose exec -T postgres sh -c "psql -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -v ON_ERROR_STOP=1" < antcore/src/main/resources/db/chat-log-low-confidence.sql
    exit 0
  fi
  i=$((i + 1))
  sleep 5
done

echo "chat_log is not ready. low_confidence column was not added." >&2
exit 1
