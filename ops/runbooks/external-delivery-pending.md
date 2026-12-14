# External delivery: pending operations

Tasks that need real infrastructure. Code, tests, and scripts are in place; run
these when a staging project, FCM app, and database access exist.

| Task | Needs | Script |
|------|-------|--------|
| T054 web push E2E | FCM project, VAPID key, Playwright | `e2e/push.mjs` |
| T074 activation drill | staging worker/API, one provider credential | `ops/runbooks/external-delivery.md` |
| T086 E2E + soak | staging with active provider | `e2e/run.mjs` |
| T087 Terraform plan | GCP credentials, state bucket | `ops/scripts/terraform-plan.sh` |
| T089 migration on backup | restored staging database | `ops/scripts/check-migration.sh` |

Record every result in `specs/006-external-delivery-channels/evidence/release-evidence.md`
and mark the task in `tasks.md` only after it passes.

## T054: web push E2E

Create a Firebase web app, enable Cloud Messaging, and copy the public config.
Install Playwright once:

```sh
npm install --prefix e2e
```

Run against staging (use a real test user token):

```sh
export BASE_URL=https://staging.example.com
export E2E_TOKEN='<firebase-id-token>'
export E2E_FCM_PROJECT_ID='<project-id>'
export E2E_FCM_VAPID_PUBLIC_KEY='<vapid-public-key>'
export E2E_FIREBASE_API_KEY='<web-api-key>'
export E2E_FIREBASE_APP_ID='<web-app-id>'
export E2E_FIREBASE_MESSAGING_SENDER_ID='<sender-id>'
npm run push --prefix e2e
```

Expect: one visible notification, `delivered` within the timeout, no token or
body in backend logs. Without FCM variables the script exits 0 with a skip, so a
skip is not evidence.

## T074: activation and rollback drill

Follow `ops/runbooks/external-delivery.md`. Short version:

1. Deploy with `EXTERNAL_DELIVERY_PROVIDER=none`; scheduling email/webpush must
   return `channel_not_active`.
2. Set the provider and its secret/from settings; roll the worker, then the API.
3. Verify `provider_configuration_changed` in logs and send one real message.
4. Schedule a notification, switch back to `none`, restart, and confirm pending
   work ends in a controlled failure, not a duplicate.
5. Record operator, date, timings, notification ids, and log excerpts.

## T086: staging E2E and soak

With the provider active, run the normal E2E suite against staging:

```sh
BASE_URL=https://staging.example.com E2E_TOKEN='<token>' node e2e/run.mjs
```

Then run the 1,000-notification matrix. Acceptance: scheduling accepted within
60s, `delivered` within 5s at the target rate, zero duplicate deliveries, and no
email/token/body in logs.

## T087: Terraform plan

```sh
export TF_STATE_BUCKET='<state-bucket>'
ops/scripts/terraform-plan.sh staging
ops/scripts/terraform-plan.sh production
```

The script uses `terraform`, falling back to `tofu`, and runs `fmt -check`,
`init`, `validate`, and `plan`. Without `TF_STATE_BUCKET` it uses a local
backend, which is only suitable for validation. Check that no secret value
appears in either plan.

## T089: migration on a restored backup

Restore the staging backup to a disposable instance, then:

```sh
export DATABASE_URL='postgresql://user:pass@host:5432/db'
APPLY=1 ops/scripts/check-migration.sh
```

The script applies V4 on the restored copy and reports duration, then checks
channel values, new columns, the destination table, the one-active index, and
the validated channel constraint. Document duration and lock behavior in
`ops/runbooks/external-delivery.md`.

## Already closed

- T088 Kubernetes validation: kubeconform, conftest (5/5), kustomize renders.
- T090 Temporal replay: `WorkflowReplayTest` replays both captured histories.
