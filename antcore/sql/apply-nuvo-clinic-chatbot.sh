#!/bin/sh
# Run on the deploy host from any directory while the Postgres container is up.
# Uses that container's own POSTGRES_USER. Does not read a password.
# Inserts one Nuvo Clinic chatbot when that tenant has none. Safe to repeat.
set -eu
cd "$(dirname "$0")/../.."

i=0
while [ "$i" -lt 6 ]; do
  if docker compose exec -T postgres sh -c "psql -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -tAc \"SELECT to_regclass('public.chatbot_agent')\"" | grep -q chatbot_agent; then
    docker compose exec -T postgres sh -c "psql -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -v ON_ERROR_STOP=1" < antcore/sql/nuvo-clinic-chatbot.sql
    exit 0
  fi
  i=$((i + 1))
  sleep 5
done

echo "chatbot_agent is not ready. Nuvo Clinic chatbot was not inserted." >&2
exit 1
