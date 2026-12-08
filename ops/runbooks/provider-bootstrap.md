# Provider bootstrap

One-time setup performed by a human with project-owner and billing access.
Nothing in this runbook places OAuth client secrets in git or Terraform state.

## 1. Projects and billing

Create two dedicated projects (separate quotas and IAM boundaries):

- `notifications-staging`
- `notifications-production`

Link each to the billing account. Do not reuse the portfolio project.

## 2. Bootstrap state and Workload Identity Federation

The state bucket must exist before either environment root can use its remote
backend. Run bootstrap once with local state, then migrate it if desired.

```sh
terraform -chdir=infra/bootstrap init
terraform -chdir=infra/bootstrap apply \
  -var="project_id=notifications-staging" \
  -var="state_bucket_name=<globally-unique-state-bucket>" \
  -var="github_owner=<github-owner>" \
  -var="github_repository=<repo>"
```

Capture `state_bucket`, `deployer_service_account`, and
`workload_identity_provider` from the outputs. Configure the GitHub Actions
workflow with those values. The bucket has versioning and a locked retention
policy; it is shared by both environment prefixes (`envs/staging` and
`envs/production`).

If staging and production live in different projects, run bootstrap once per
project with a separate state bucket, or create both projects first and pass
the shared bucket name. The deployer service account is scoped to one project.

## 3. Environment backend

```sh
terraform -chdir=infra/envs/staging init \
  -backend-config="bucket=<state_bucket>"
terraform -chdir=infra/envs/production init \
  -backend-config="bucket=<state_bucket>"
```

Copy `terraform.tfvars.example` to an untracked `terraform.tfvars` and fill in
project, domain, DNS zone, billing account, deployer account, image digest, and
operator CIDRs. Never commit `*.tfvars`.

## 4. Google OAuth client

In **APIs & Services > Credentials**:

1. Create an OAuth client of type **Web application**.
2. Authorized JavaScript origins: `https://app.staging.<base_domain>` and
   `https://app.production.<base_domain>` (plus `http://localhost:5173` for
   local development).
3. Authorized redirect URI:
   `https://<project-id>.firebaseapp.com/__/auth/handler`.

Keep the client ID (public) and client secret (private). Record the client ID
for the Identity Platform provider setup; the frontend receives the Firebase
web config from Terraform outputs. Store the secret in Secret Manager:

```sh
printf '%s' "$GOOGLE_OAUTH_CLIENT_SECRET" | \
  infra/bootstrap/seed-provider-secrets.sh \
  notifications-google-oauth-client-secret notifications-staging
```

## 5. GitHub OAuth app

In **GitHub > Settings > Developer settings > OAuth Apps** create an app with:

- Homepage URL: `https://app.staging.<base_domain>`
- Authorization callback URL:
  `https://<project-id>.firebaseapp.com/__/auth/handler`

Store the client secret with `seed-provider-secrets.sh` under
`notifications-github-oauth-client-secret`. The client ID is public and belongs
in `AUTH_GITHUB_CLIENT_ID`.

## 6. Enable providers in Identity Platform

The Terraform module creates the Identity Platform config, email/password
provider, Firebase web app, and authorized domains. OAuth provider resources are
disabled by default (`manage_oauth_providers = false`) so no client secret enters
state.

Enable Google and GitHub in **Identity Platform > Providers** using the client
IDs from steps 4 and 5 and read each secret from Secret Manager. The console
writes the secret directly; do not paste it into a `.tfvars` file.

## 7. DNS and domain verification

- Ensure the public Cloud DNS zone for `base_domain` exists and is delegated.
- `infra/modules/load-balancer` creates the `api.<env>.<base_domain>` A record.
- `infra/modules/cloud-run` creates the `app.<env>.<base_domain>` CNAME and
  domain mapping. Verify the domain in **Search Console** when Cloud Run asks
  for it.

## 8. First plan

```sh
terraform -chdir=infra/envs/staging plan -out=staging.tfplan
terraform -chdir=infra/envs/staging show -json staging.tfplan > staging.plan.json
conftest test --policy infra/policies staging.plan.json
```

Review the plan, confirm the staging project, then apply. Production requires a
separate reviewed plan and the production project.
