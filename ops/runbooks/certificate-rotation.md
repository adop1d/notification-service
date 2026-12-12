# Certificate rotation runbook

cert-manager issues the Temporal mTLS certificates and the internal UI
certificate. GKE managed certificates cover the public API host. Cloud Run
manages the frontend certificate.

## Inventory

| Certificate | Namespace | Secret | Renewal |
|---|---|---|---|
| `temporal-ca` | cert-manager | `temporal-ca` | 10 years, manual |
| `temporal-internode` | temporal | `temporal-internode-tls` | 1 year, 30 days before expiry |
| `temporal-frontend` | temporal | `temporal-frontend-tls` | 1 year, 30 days before expiry |
| `temporal-client` | notifications | `temporal-client-tls` | 1 year, 30 days before expiry |
| API managed certificate | GKE | Google-managed | automatic |

## Detection

- `certificate_expiry` alert from the uptime check for the public API.
- `kubectl get certificate -A` shows `READY=False` or expiry inside 14 days.
- Temporal clients fail with TLS handshake errors after a failed renewal.

## Rotation

1. Leaf certificates renew automatically through the `temporal-ca`
   ClusterIssuer. Confirm the new secret version:
   `kubectl -n temporal get certificate temporal-frontend -o yaml`.
2. Restart the Temporal server deployments to load the new server certificate.
3. Restart the backend API/worker so the gRPC client reloads
   `temporal-client-tls`.
4. Restart the UI deployment so it reloads the frontend secret.
5. If the CA itself must rotate, issue the new CA first, keep the old CA
   secret, then reissue all leaves. Both CAs must be trusted during the
   overlap; the chart mounts one CA, so schedule a short maintenance window.
6. For the public API, confirm the managed certificate status is `Active` in
   the load balancer; no manual action is normally required.

## Audit

Record certificate serial numbers, `notBefore`/`notAfter`, secret versions,
who triggered the rotation, and the restart timestamps. Never print private
keys or base64 secret data.

## Failed rotation recovery

- Inspect `Certificate`, `CertificateRequest`, `Order`, and `Challenge`
  resources; the failing condition names the DNS or issuer problem.
- Keep the previous `kubernetes.io/tls` secret until the new one is `Ready`.
- `cmctl renew <certificate>` forces a retry; do not delete the issuer.
- If a workload cannot start, roll back to the previous secret version and
  restart it. The old certificate remains valid until its `notAfter`.
- If the public certificate fails, check DNS authorization and the load
  balancer; traffic over plaintext is never enabled as a fallback.
