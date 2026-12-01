# US5 evidence — Kubernetes manifests

Date: 2026-11-30

## Manifests

| File | Resources |
|------|-----------|
| `k8s/configmap.yaml` | ConfigMap `notifications-config` with `TEMPORAL_ADDRESS`, `POSTGRES_URL`, `HTTP_PORT`, and `init.sql` (byte-for-byte copy of `backend/src/main/resources/db/migration/DatabaseMigration.sql`) |
| `k8s/secret.yaml` | Secret `notifications-secret` with `POSTGRES_USER` / `POSTGRES_PASSWORD` |
| `k8s/postgres.yaml` | PVC `postgres-data` (1 Gi), Deployment/Service `postgres` |
| `k8s/temporal.yaml` | Deployment/Service `temporal` (7233) |
| `k8s/temporal-ui.yaml` | Deployment/Service `temporal-ui` (Service 8082 → container 8080) |
| `k8s/backend` (`deployment.yaml`, `service.yaml`) | Deployment/Service `backend` (8080, `envFrom` ConfigMap + Secret, `/health` probes) |
| `k8s/frontend.yaml` | Deployment/Service `frontend` (80, `/` probes) |
| `k8s/ingress.yaml` | `/api`, `/ws`, `/health` → `backend:8080`; `/` → `frontend:80` |

Redis is not deployed. Images expected: `notifications/backend:1.0.0`,
`notifications/frontend:1.0.0`.

## Validation commands and results

```sh
kubectl apply --dry-run=server -f k8s/
# error validating ... failed to download openapi: the server could not find the requested resource
kubectl config current-context
# error: current-context is not set

kubectl apply --dry-run=client --validate=false -f k8s/
# error validating ... failed to get current server API group list (no API server)
```

The local machine has no Kubernetes cluster and no `kind`, `minikube`, or `k3d`
binary, so both server-side and client-side `kubectl apply` validation require an API
server that does not exist. Kubernetes validation is therefore **unverified** for this
release, per the US5 fallback in `quickstart.md`.

Structural check performed instead:

```sh
python3 - <<'PY'
import glob, json, yaml
for f in sorted(glob.glob('k8s/*.yaml')):
    docs = [d for d in yaml.safe_load_all(open(f)) if d]
    print(f, len(docs), [d.get('kind') for d in docs])
json.load(open('k8s/grafana-dashboard.json'))
PY
```

Result:

```text
k8s/configmap.yaml 1 ['ConfigMap']
k8s/deployment.yaml 1 ['Deployment']
k8s/frontend.yaml 2 ['Deployment', 'Service']
k8s/ingress.yaml 1 ['Ingress']
k8s/postgres.yaml 3 ['PersistentVolumeClaim', 'Deployment', 'Service']
k8s/secret.yaml 1 ['Secret']
k8s/service.yaml 1 ['Service']
k8s/temporal-ui.yaml 2 ['Deployment', 'Service']
k8s/temporal.yaml 2 ['Deployment', 'Service']
grafana-dashboard.json parses
```

`kubectl apply --dry-run=client -f k8s/` also tries to parse
`k8s/grafana-dashboard.json` (a dashboard, not a manifest); apply only the `*.yaml`
files in a real cluster.

## Unverified / follow-ups

- Server-side schema validation and rollout readiness: **unverified** (no cluster).
- `init.sql` runs only on an empty `postgres-data` volume; schema upgrades on an
  existing volume are not automated.
- Ingress assumes an ingress controller and DNS for the UI; TLS is not configured.
- The frontend image's nginx proxies `/api` and `/ws` to `backend:8080`, so the
  Ingress routes for those paths are redundant but harmless when the UI is served
  through the same host.
