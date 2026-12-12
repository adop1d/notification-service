# Infrastructure

Terraform for two isolated environments. Staging and production are separate
GCP projects and separate state prefixes in the same locked GCS bucket. State
backend credentials come from Workload Identity Federation in CI or from
`gcloud auth application-default login` locally.

## Layout

| Path | Purpose |
|------|---------|
| `bootstrap/` | One-time project APIs, locked state bucket, GitHub WIF, deployer IAM |
| `modules/network/` | VPC, GKE subnet, Private Service Access, Cloud NAT, firewalls, private DNS |
| `modules/gke/` | Private regional GKE Standard cluster, system/general pools, Workload Identity |
| `modules/cloudsql/` | Private PostgreSQL 16 app and Temporal instances, TLS, users, backups/PITR |
| `modules/artifact-registry/` | Immutable Docker repository |
| `modules/secrets/` | Secret Manager containers/versions and ESO/api/worker GSAs |
| `modules/identity-platform/` | Identity Platform, email/password, Firebase web app config |
| `modules/load-balancer/` | Static IP, managed certificate, Cloud Armor, TLS 1.2 policy, DNS |
| `modules/cloud-run/` | Frontend service, probes, public invoker, domain mapping |
| `modules/observability/` | 30-day log bucket/sink, error/latency/queue/delivery alerts |
| `modules/budget/` | 80% actual and 120% forecast billing alerts |
| `envs/staging/`, `envs/production/` | Environment roots |
| `policies/` | OPA/Rego plan policies and tests |

## Bootstrap

Follow `ops/runbooks/provider-bootstrap.md`. In short:

```sh
terraform -chdir=infra/bootstrap init
terraform -chdir=infra/bootstrap apply -var-file=...
```

Then initialize each root with the state bucket:

```sh
terraform -chdir=infra/envs/staging init -backend-config="bucket=<state_bucket>"
terraform -chdir=infra/envs/production init -backend-config="bucket=<state_bucket>"
```

Copy each `terraform.tfvars.example` to an untracked `terraform.tfvars`. The
production root requires an immutable frontend digest; the staging root can use
the Cloud Run placeholder until the first build.

The one provider-console exception is enabling Google and GitHub OAuth in
Identity Platform, using public client IDs plus secrets read from Secret
Manager. Terraform creates the config, email/password provider, Firebase web
app, and authorized domains; no OAuth client secret enters state or git.

## Plan, policy, apply

```sh
terraform -chdir=infra/envs/staging plan -out=staging.tfplan
terraform -chdir=infra/envs/staging show -json staging.tfplan > staging.plan.json
conftest test --policy infra/policies staging.plan.json
opa test infra/policies
```

Apply only after the plan is reviewed and the policy gate passes. Never apply
production from a staging plan or staging credentials.

## Teardown

`infra/teardown.sh` refuses unknown environments, a state project that does not
match `notifications-<env>`, and production unless
`CONFIRM_PRODUCTION_DESTROY=notifications-production` is set.

```sh
infra/teardown.sh staging
```

Cloud SQL and GKE deletion protection are disabled for staging so the
destroy/recreate drill is possible. Production keeps deletion protection on.
