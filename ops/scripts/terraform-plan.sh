#!/usr/bin/env bash
# Terraform plan for an environment (T087). Requires cloud credentials and a
# state bucket in TF_STATE_BUCKET; validates first so syntax errors fail fast.
set -euo pipefail

env_name="${1:-staging}"
root="$(cd "$(dirname "$0")/../.." && pwd)"
env_dir="$root/infra/envs/$env_name"
cmd="${TERRAFORM:-terraform}"

if [[ ! -d "$env_dir" ]]; then
  echo "unknown environment: $env_name" >&2
  exit 2
fi
if ! command -v "$cmd" >/dev/null 2>&1; then
  if command -v tofu >/dev/null 2>&1; then
    cmd=tofu
  else
    echo "terraform (or tofu) is required" >&2
    exit 2
  fi
fi

"$cmd" fmt -check -recursive "$root/infra"
(
  cd "$env_dir"
  if [[ -n "${TF_STATE_BUCKET:-}" ]]; then
    "$cmd" init -input=false -backend-config="bucket=$TF_STATE_BUCKET"
  else
    echo "TF_STATE_BUCKET is unset; using the local backend" >&2
    "$cmd" init -input=false -backend=false
  fi
  "$cmd" validate
  "$cmd" plan -input=false -out=plan.out
)
