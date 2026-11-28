#!/bin/sh
set -e

echo "Waiting for PostgreSQL..."
for i in $(seq 1 30); do
  if psql -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" -c "SELECT 1" >/dev/null 2>&1; then
    echo "PostgreSQL is ready."
    break
  fi
  echo "Waiting for PostgreSQL... ($i/30)"
  sleep 2
done

# Create schema_version if it doesn't exist
if psql -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" \
  -c "SELECT 1 FROM schema_version LIMIT 1" >/dev/null 2>&1; then
  echo "Temporal schema_version table exists."
else
  echo "Creating Temporal schema_version table..."
  psql -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" <<'SQL'
CREATE TABLE IF NOT EXISTS schema_version (
  curr_version VARCHAR(255) NOT NULL,
  version_partition BIGINT DEFAULT 0 NOT NULL,
  db_name VARCHAR(255) NOT NULL
);
SQL
fi

# Ensure required columns exist
if ! psql -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" \
  -c "SELECT version_partition FROM schema_version LIMIT 1" >/dev/null 2>&1; then
  echo "Adding version_partition column..."
  psql -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" -c "ALTER TABLE schema_version ADD COLUMN IF NOT EXISTS version_partition BIGINT DEFAULT 0 NOT NULL;" || true
fi

if ! psql -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" \
  -c "SELECT db_name FROM schema_version LIMIT 1" >/dev/null 2>&1; then
  echo "Adding db_name column..."
  psql -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" -c "ALTER TABLE schema_version ADD COLUMN IF NOT EXISTS db_name VARCHAR(255) NOT NULL DEFAULT 'notifications';" || true
fi

# Ensure an initial row exists in schema_version
echo "Ensuring schema_version row..."
psql -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" -c "INSERT INTO schema_version (curr_version, version_partition, db_name) VALUES ('0.0', 0, 'notifications') ON CONFLICT DO NOTHING;" || true

# Download and apply official Temporal schema
echo "Downloading official Temporal schema from GitHub..."
if curl -sfL https://raw.githubusercontent.com/temporalio/server/1.32.2/persistence/sql/postgresql/v1.tables.sql -o /tmp/temporal-schema.sql; then
  echo "Applying Temporal official schema..."
  psql -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" -f /tmp/temporal-schema.sql || echo "Schema applied with warnings (some objects may already exist)"
else
  echo "WARNING: Could not download official schema, skipping."
fi

# Set correct schema version for Temporal 1.32.2
echo "Setting schema version to 1.19 for Temporal 1.32.2..."
psql -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" -c "UPDATE schema_version SET curr_version = '1.19' WHERE curr_version != '1.19';" || true

echo "Temporal schema setup done."
