# Notification Scheduler

Servicio de notificaciones programadas con entrega duradera: API REST para programar mensajes a una hora dada, entrega en tiempo real vía WebSocket y workflows con Temporal que sobreviven reinicios, cancelación antes del push y reintentos con backoff ante desconexiones.

## Stack

| Layer | Technology | Role |
|-------|------------|------|
| API | Java 21 + Vert.x 4.5.11 | REST API (`POST/GET/DELETE /api/v1/notifications`, `GET /api/v1/notifications/stats`) y OpenAPI en el puerto 8081 |
| Durable orchestration | Temporal Server + Temporal UI | Workflows durables que sobreviven reinicios, retries y cancelación |
| Real-time delivery | WebSocket (`/ws/notifications?userId=`) | Push al navegador cuando el usuario está conectado |
| Persistence | PostgreSQL 16 | Notificaciones, estados, índices de idempotencia y schema de Temporal |
| Cache / pub-sub | Redis 7 | Métricas y seguimiento de conexión (single-instance; sin fallback cross-instance) |
| Frontend | Vite + vanilla JS + nginx | UI para programar, listar y cancelar notificaciones |
| Observability | Prometheus + Grafana | Métricas del backend en `/metrics` y dashboard **Scheduled Notifications** |
| Tests | JUnit / Vitest / Playwright | Unit, frontend y e2e (`node e2e/run.mjs`) |
| Deploy | Docker Compose · Kubernetes | `docker compose up` local; manifiestos en `k8s/` |

## Run it

Desde la raíz del repositorio:

```sh
docker compose up -d --build
```

Servicios disponibles:

- UI: <http://localhost:3000>
- API / health: <http://localhost:8080/health>
- OpenAPI contract: <http://localhost:8081/openapi.json>
- Temporal UI: <http://localhost:8082>

Flujo rápido: abre la UI, escribe un `userId`, haz clic en **Apply**, luego programa una notificación unos segundos adelante. La fila pasa de `scheduled` a `delivered` cuando el mensaje WebSocket llega.

### Observabilidad (Prometheus + Grafana)

```sh
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d --build
```

- Prometheus: <http://localhost:9090> (scrapea `/metrics` del backend)
- Grafana: <http://localhost:3001> — dashboard **Scheduled Notifications**

Métricas: `notifications_total{status}`, `notification_delivery_latency_seconds` (histogram), `websocket_connections_active`, `event_loop_lag_seconds`.

## API

| Método | Ruta | Descripción |
|--------|------|-------------|
| `POST` | `/api/v1/notifications` | Programa una notificación (body: `userId`, `title`, `body`, `scheduledAt`, `channel`, opcional `idempotencyKey`) |
| `GET` | `/api/v1/notifications` | Lista notificaciones (filtrables por `userId`, `status`, `channel`) |
| `GET` | `/api/v1/notifications/:id` | Detalle de una notificación |
| `DELETE` | `/api/v1/notifications/:id` | Cancela una notificación programada |
| `GET` | `/api/v1/notifications/stats` | Estadísticas agregadas por estado |
| `GET` | `/ws/notifications?userId=` | WebSocket de entrega en tiempo real |

Contrato OpenAPI 3: `specs/001-scheduled-notifications/contracts/openapi.yaml` (y `specs/002-add-temporal-durable-delivery/contracts/openapi.yaml` para la entrega duradera).

## Tests

```sh
cd backend && mvn test
cd frontend && npm test
```

- Backend: actividades, ramas del workflow y métricas; `mvn test` pasa.
- Frontend: filtrado, mapeo de errores de API, formulario de scheduling (incluyendo claves de idempotencia), lista de notificaciones y reconexión WebSocket.

## End-to-end

Con el stack levantado desde la raíz del repositorio:

```sh
node e2e/run.mjs
```

El runner cubre: happy path, duplicados idempotentes, cancel antes y después de la entrega, offline-then-reconnect y comportamiento con Temporal no disponible. Imprime `E2E PASS` o `E2E FAIL: <reason>` y sale con código no-cero en fallo. `--break-delivery` programa una notificación, detiene el backend y espera que la entrega falle (exit 1).

## Kubernetes

```sh
kubectl apply --dry-run=server -f k8s/
```

Los manifiestos cubren PostgreSQL, Temporal, Temporal UI, backend, frontend e Ingress. Requieren las imágenes `notifications/backend:1.0.0` y `notifications/frontend:1.0.0`. Un cluster local no está incluido; consulta
[specs/003-release-readiness/evidence/kubernetes.md](specs/003-release-readiness/evidence/kubernetes.md) para el estado de validación.

## Documentación

- [Quickstart](specs/003-release-readiness/quickstart.md) — flujos detallados y salida esperada
- [Spec scheduled notifications](specs/001-scheduled-notifications/spec.md) · [Plan](specs/001-scheduled-notifications/plan.md) · [Tasks](specs/001-scheduled-notifications/tasks.md)
- [Spec durable delivery (Temporal)](specs/002-add-temporal-durable-delivery/spec.md) · [Plan](specs/002-add-temporal-durable-delivery/plan.md) · [Tasks](specs/002-add-temporal-durable-delivery/tasks.md)
- [Spec release readiness](specs/003-release-readiness/spec.md) · [Plan](specs/003-release-readiness/plan.md) · [Tasks](specs/003-release-readiness/tasks.md)
- [Evidence](specs/003-release-readiness/evidence/) — E2E, observabilidad, constitución y resultados de Kubernetes
