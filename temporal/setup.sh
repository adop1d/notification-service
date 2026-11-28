#!/bin/sh
set -e

echo "Waiting for PostgreSQL / Temporal schema setup..."
for i in $(seq 1 30); do
  if temporal operator schema setup \
    --db postgres \
    --connect-addr postgres:5432 \
    --connect-user notifications \
    --connect-password notifications \
    --connect-database notifications 2>/dev/null; then
    echo "Temporal schema setup done."
    exit 0
  fi
  echo "Temporal schema setup attempt $i/30 failed, retrying in 5s..."
  sleep 5
done

echo "Temporal schema setup failed after 30 attempts" >&2
exit 1
