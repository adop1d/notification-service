#!/usr/bin/env bash
# Checks the V4 external delivery schema on a restored database (T089).
# Read-only by default; set APPLY=1 on a disposable restored copy to run the
# migration and print its duration.
set -euo pipefail

: "${DATABASE_URL:?set DATABASE_URL to the restored staging database}"
root="$(cd "$(dirname "$0")/../.." && pwd)"
migration="$root/backend/src/main/resources/db/migration/V4__external_delivery_channels.sql"

if [[ "${APPLY:-0}" == "1" ]]; then
  start=$(date +%s)
  psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f "$migration"
  echo "V4 duration: $(( $(date +%s) - start ))s"
fi

psql "$DATABASE_URL" -v ON_ERROR_STOP=1 <<'SQL'
\echo 'rows with an unknown channel (must be 0):'
SELECT count(*) FROM notifications WHERE channel NOT IN ('websocket', 'email', 'webpush');
\echo 'V4 columns:'
SELECT column_name, data_type FROM information_schema.columns
 WHERE table_name = 'notifications' AND column_name IN ('error_code', 'provider_message_id')
 ORDER BY column_name;
\echo 'delivery_destinations table:'
SELECT to_regclass('public.delivery_destinations') AS table_name;
\echo 'one-active index:'
SELECT indexname FROM pg_indexes
 WHERE tablename = 'delivery_destinations' AND indexname = 'delivery_destinations_one_active';
\echo 'channel constraint:'
SELECT conname, convalidated FROM pg_constraint
 WHERE conrelid = 'notifications'::regclass AND contype = 'c';
SQL
