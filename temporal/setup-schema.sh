#!/bin/sh
set -e

echo "Waiting for PostgreSQL..."
for i in $(seq 1 30); do
  if PGPASSWORD=notifications psql -h postgres -p 5432 -U notifications -d notifications -c "SELECT 1" >/dev/null 2>&1; then
    echo "PostgreSQL is ready."
    break
  fi
  echo "Waiting for PostgreSQL... ($i/30)"
  sleep 2
done

# Check if Temporal schema_version already exists
if PGPASSWORD=notifications psql -h postgres -p 5432 -U notifications -d notifications \
  -c "SELECT 1 FROM schema_version LIMIT 1" >/dev/null 2>&1; then
  echo "Temporal schema already initialized."
  exit 0
fi

echo "Creating Temporal schema_version table..."
PGPASSWORD=notifications psql -h postgres -p 5432 -U notifications -d notifications <<'SQL'
CREATE TABLE IF NOT EXISTS schema_version (
  version VARCHAR(255) NOT NULL
);
SQL

echo "Temporal schema setup done."
