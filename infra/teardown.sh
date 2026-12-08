#!/usr/bin/env bash
# Destroy one environment. Refuses unknown environments and production unless
# the operator repeats the exact production project id.
set -euo pipefail

env="${1:-}"
case "$env" in
  staging|production) ;;
  *) echo "usage: $0 staging|production" >&2; exit 64 ;;
esac

root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
dir="$root/envs/$env"

project="$(terraform -chdir="$dir" output -raw project_id)"
if [[ "$project" != "notifications-$env" ]]; then
  echo "refusing: state project '$project' does not match environment '$env'" >&2
  exit 1
fi

if [[ "$env" == "production" && "${CONFIRM_PRODUCTION_DESTROY:-}" != "$project" ]]; then
  echo "refusing production destroy; set CONFIRM_PRODUCTION_DESTROY=$project" >&2
  exit 1
fi

terraform -chdir="$dir" destroy
