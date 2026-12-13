#!/bin/sh
# Run on the deploy host from any directory while the Postgres container is up.
# Uses that container's own POSTGRES_USER. Does not read a password.
# Widens telemetry_log.action from varchar(64) to varchar(128).
# Safe to repeat.
set -eu
cd "$(dirname "$0")/../.."

i=0
while [ "$i" -lt 6 ]; do
  if docker compose exec -T postgres sh -c "psql -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -tAc \"SELECT to_regclass('public.telemetry_log')\"" | grep -q telemetry_log; then
    docker compose exec -T postgres sh -c "psql -U \"\$POSTGRES_USER\" -d \"\$POSTGRES_DB\" -v ON_ERROR_STOP=1" < antcore/src/main/resources/db/telemetry-action-width.sql
    exit 0
  fi
  i=$((i + 1))
  sleep 5
done

echo "telemetry_log is not ready. action column was not widened." >&2
exit 1
