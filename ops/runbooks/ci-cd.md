# CI/CD operations

## Pipeline shape

1. `ci.yml` runs on every pull request: backend tests, frontend tests/build,
   gitleaks, image scans/SBOM, Terraform format/validate, kubeconform,
   conftest, kustomize builds, and actionlint.
2. `build.yml` runs on `main`: builds each image once, pushes by digest to
   Artifact Registry, signs with cosign, and uploads `image-digests.json`.
3. `cd-staging.yml` follows a successful build, applies staging Terraform,
   migrates, deploys the built digest, seeds the test user, runs smoke/E2E and
   the cross-replica WebSocket check, and rolls back on failure.
4. `cd-production.yml` follows a successful staging deploy and needs the
   protected `production` environment approval. It downloads the staging
   artifact, scans the exact digests again, and deploys them. It never rebuilds.
5. `scheduled-security.yml` scans daily and opens one dated issue for findings
   and Terraform drift.

## Public repository and credentials

The repository is public. It must never contain Terraform state, `*.tfvars`,
service-account keys, certificates or `.env` files; `.gitignore` excludes them
and gitleaks runs on every pull request.

CI is credential-free: `ci.yml` only runs tests, scans, Terraform format/init
with `-backend=false` and `validate`, kubeconform, conftest, kustomize builds and
actionlint. It needs no GCP variables or secrets.

Cloud plan/apply is deliberately deferred. Until the end, run it from **GCP
Cloud Shell** with the project owner's Google account, not from GitHub. No Workload
Identity Federation binding, static key or deployer secret is required in
GitHub for that path.

Deploy workflows use Workload Identity only if they are enabled later; they run
from `main` after a successful build, never on fork pull requests. Third-party
Actions are pinned by commit SHA with the human-readable tag in a comment.

## Required GitHub configuration

Variables:

- `GCP_PROJECT_ID`
- `GCP_REGION`
- `GCP_WORKLOAD_IDENTITY_PROVIDER`
- `GCP_DEPLOYER_SERVICE_ACCOUNT`
- `GCP_STATE_BUCKET`

Secrets:

- `GCP_STAGING_TFVARS` — staging variable file, including `billing_account` and
  `notification_channels`
- `GCP_PRODUCTION_TFVARS` — production variable file

The staging workflow does not need an `E2E_TOKEN` secret; it seeds the dedicated
test user and mints a token. Production E2E uses an environment-scoped
`E2E_TOKEN` only if one is deliberately configured.

## Access and protection

- Authentication uses Workload Identity Federation. No service-account JSON
  keys exist in GitHub, and none may be added.
- The `production` environment requires manual reviewers; branches are
  restricted to `main`.
- The deployer service account has the roles listed in
  `infra/bootstrap/main.tf`; only the E2E password secret grants it
  `secretAccessor` beyond those project roles.
- Environment secrets are scoped per environment. A staging value must never be
  copied to production.

## Rollback

Both deploy workflows run `kubectl rollout undo` for the backend deployments on
failure. Cloud Run keeps the previous frontend revision, so shift traffic back
with `gcloud run services update-traffic` if the new revision fails smoke tests.
Rollback restores availability first; fix forward afterwards.

## Verification checklist

- CI is green on the pull request.
- Build artifact contains signed digests.
- Staging deploy, migration, smoke, E2E, and cross-replica WebSocket pass.
- Production approval is recorded and the same digests are deployed.
- Scheduled scans show no unexcepted critical/high finding.
