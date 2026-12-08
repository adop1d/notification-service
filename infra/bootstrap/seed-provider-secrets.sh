#!/usr/bin/env bash
# Seed a Secret Manager secret from stdin. Usage:
#   printf '%s' "$VALUE" | infra/bootstrap/seed-provider-secrets.sh <secret-id> <project-id>
set -euo pipefail

secret="${1:-}"
project="${2:-${GOOGLE_CLOUD_PROJECT:-}}"

if [[ -z "$secret" || -z "$project" ]]; then
  echo "usage: $0 <secret-id> <project-id>" >&2
  exit 64
fi

if [[ -t 0 ]]; then
  echo "refusing to read a secret from a terminal; pipe it on stdin" >&2
  exit 64
fi

if ! command -v gcloud >/dev/null 2>&1; then
  echo "gcloud is required" >&2
  exit 69
fi

gcloud secrets describe "$secret" --project="$project" >/dev/null
gcloud secrets versions add "$secret" --project="$project" --data-file=-
