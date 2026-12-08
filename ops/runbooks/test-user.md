# Staging test user

Remote E2E runs need one dedicated Identity Platform user. The user exists only
in staging; production credentials must never open a staging session. T117
checks that separation.

## One-time setup

1. Create the secret container (Terraform owns it) and add the password
   out of band. The value is never committed or logged:

   ```sh
   gcloud secrets versions add notifications-e2e-user-password \
     --project=notifications-staging --data-file=-
   ```

2. As an operator with `roles/identitytoolkit.admin`, seed the user:

   ```sh
   GCP_PROJECT_ID=notifications-staging \
     node e2e/scripts/seed-test-user.mjs --email=e2e@example.com
   ```

   The script reads the password from Secret Manager, creates the user if
   missing, and prints only the email.

3. The CI deployer service account reads the same secret and creates/looks up
   the user during the staging deploy. It needs `roles/secretmanager.secretAccessor`
   on that secret only (granted by `infra/modules/secrets`) and
   `roles/identitytoolkit.admin` from bootstrap.

## Running E2E

`cd-staging.yml` seeds the user, signs in with `AUTH_API_KEY`, masks the ID
token, and passes it as `--token`. For a manual run:

```sh
E2E_API_KEY=<staging-api-key> \
E2E_EMAIL=e2e@example.com \
E2E_PASSWORD=<from-secret-manager> \
node e2e/run.mjs --base-url=https://api.staging.example.com
```

An already minted token can be passed with `--token` or `E2E_TOKEN`.

## Rules

- Never print, commit, or paste the password or ID token.
- Do not reuse this user in production or grant it production roles.
- Rotate the password by adding a new Secret Manager version and re-seeding.
