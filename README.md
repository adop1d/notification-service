# Notification Scheduler

<img src="frontend/public/favicon.svg" alt="" width="64" height="64" align="center" />

Servicio de notificaciones programadas con entrega duradera: API REST para programar mensajes a una hora dada, entrega en tiempo real vía WebSocket y workflows con Temporal que sobreviven reinicios, cancelación antes del push y reintentos con backoff ante desconexiones. La interfaz React muestra la actividad paginada, avisa cada entrega en vivo y explica el resultado (`delivered`, `failed`, `undelivered`).

![Panel de notificaciones](docs/screenshots/frontend.png)

## Stack

| Layer | Technology | Role |
|-------|------------|------|
| API | Java 21 + Vert.x 4.5.11 | REST API (`POST/GET/DELETE /api/v1/notifications`, `GET /api/v1/notifications/stats`) y OpenAPI en el mismo puerto HTTP |
| Durable orchestration | Temporal Server + Temporal UI | Workflows durables que sobreviven reinicios, retries y cancelación |
| Real-time delivery | WebSocket + Pub/Sub | Push al navegador con autenticación `bearer`; cada réplica consume su suscripción |
| Persistence | Cloud SQL PostgreSQL 16 | Notificaciones, presencia, estados e historial de Temporal |
| Auth | Identity Platform (OIDC) | Bearer en REST y en el handshake WebSocket; ownership por `sub` |
| Frontend | React 19 + Vite 6 + nginx | UI en Cloud Run con configuración runtime (`/config.js`) |
| Observability | OpenTelemetry + Cloud Trace/Monitoring + Prometheus/Grafana | Spans, logs redactados, métricas y dashboards |
| Tests | JUnit / Vitest / Playwright | Unit, frontend y e2e (`node e2e/run.mjs`) |
| Deploy | Docker Compose · GKE + Cloud Run | Compose local; CI/CD con digests y aprobación de producción |

## Run it

Desde la raíz del repositorio:

```sh
docker compose up --build
```

Un solo comando levanta PostgreSQL, ejecuta Flyway en el servicio one-shot
`migrate`, arranca Temporal, el backend y la UI. El backend espera a que la
migración termine antes de abrir el puerto HTTP.

Servicios disponibles:

- UI: <http://localhost:3000>
- API / health: <http://localhost:8080/health>
- OpenAPI contract: <http://localhost:8080/api/v1/openapi.yaml>
- Temporal UI: <http://localhost:8082>

Flujo rápido: abre la UI, escribe un `userId`, haz clic en **Apply**, luego programa una notificación unos segundos adelante. La fila pasa de `scheduled` a `delivered` cuando el mensaje WebSocket llega. En local `AUTH_MODE=disabled`; staging y producción usan Identity Platform.

### Entrega en vivo y canales externos

El canal `websocket` requiere el panel abierto: el push viaja por el WebSocket autenticado. Al llegar, la fila se actualiza, aparece un toast arriba con el título y suena un chime corto si el navegador lo permite.

Los canales `email` y `webpush` se entregan por un proveedor externo y funcionan con el panel cerrado. El usuario debe dar consentimiento antes de programar; el correo solo puede ser el verificado en su identidad (nunca un destinatario libre) y el token push se registra desde el navegador. `EXTERNAL_DELIVERY_PROVIDER` elige exactamente un proveedor (`none`, `resend` o `fcm`); `none` es el valor local por defecto y rechaza esos canales con `channel_not_active`. No hay fallback entre proveedores ni al WebSocket.

`delivered` significa que el proveedor aceptó el mensaje: no garantiza que quedara en la bandeja o que el sistema operativo lo mostrara. Los errores externos se exponen como códigos estables (`consent_required`, `destination_unverified`, `provider_rejected`, `provider_unavailable`, …) sin cuerpo crudo del proveedor ni datos personales.

Si nadie está conectado durante la ventana de reintentos, la notificación queda `undelivered` ("No entregada"). Si hubo conexión y el push falló, queda `failed` ("Fallida"). El motivo del servidor aparece en **Detalles técnicos**. Los reintentos son 12 con backoff exponencial topado en 30 s (unos 4 minutos); las filas existentes conservan el límite con el que se crearon.

La entrega por correo y push del navegador está implementada en la [spec 006](specs/006-external-delivery-channels/spec.md): Resend para correo y FCM para push, con un solo proveedor activo por despliegue.

### Actividad, paginación y cabecera

La actividad se muestra como una lista de filas unidas por separadores de 1 px (no tarjetas separadas): título y estado juntos, vista corta del cuerpo y un solo pie con las horas etiquetadas (**Programada para** / **Entregada el**) a la izquierda y las acciones a la derecha. Los intentos, el identificador y el motivo de error siguen dentro de **Detalles técnicos**.

En escritorio el formulario ocupa una barra lateral compacta de 320–380 px a la izquierda, se queda visible mientras se desplaza la actividad y solo hace scroll interno si la pantalla es más baja que el formulario. Por debajo de 1024 px se apilan y el formulario vuelve a ocupar el ancho completo.

La lista se pagina de 8 en 8 (solo en el cliente, sin cambios de API): usa las flechas o los números de página, con el rango visible siempre indicado. En pantallas estrechas el rango aparece encima de los controles, alineado a la derecha. Al cambiar filtros o de cuenta vuelve a la página 1; una entrega en vivo no cambia la página.

La cabecera agrupa cuenta, selector **ES / EN**, control de tema con etiqueta (**Claro** / **Oscuro**) y el estado **En vivo**. El estado sano se muestra sin recuadro de color, solo con el icono y el texto. En móvil usa dos filas compactas: marca y estado arriba; cuenta y preferencias abajo, con tema y cierre de sesión solo como iconos con nombre accesible, sin desbordar y sin reducir los objetivos táctiles de 44 px.

### Configuración y fail-fast

El backend lee el entorno una sola vez y valida todo antes de abrir un
listener o conectar con Temporal. Si falta o es inválido un valor de
producción, el proceso falla con un único mensaje que nombra todas las
variables afectadas, sin imprimir secretos. El contrato completo está en
[configuration.md](specs/004-gcp-production-deployment/contracts/configuration.md).

Para comprobar el fallo antes de tráfico:

```sh
docker run --rm -e APP_ENV=production -e SERVICE_ROLE=api notification-backend:local
```

### Observabilidad (Prometheus + Grafana)

```sh
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d --build
```

- Prometheus: <http://localhost:9090> (scrapea `/metrics` del backend)
- Grafana: <http://localhost:3001> — dashboard **Scheduled Notifications**

Métricas: `notifications_total{status}`, `notification_delivery_latency_seconds` (histogram), `websocket_connections_active`, `event_loop_lag_seconds`, y para canales externos `notification_external_delivery_total{channel,provider,outcome,error_code}`, `notification_external_delivery_latency_seconds`, `notification_destination_invalid_total{channel,reason}`. Las alertas están en `k8s/observability/prometheus-rules.yaml` y el runbook en `ops/runbooks/external-delivery.md`.

## API

| Método | Ruta | Descripción |
|--------|------|-------------|
| `POST` | `/api/v1/notifications` | Programa una notificación (body: `userId`, `title`, `body`, `scheduledAt`, `channel`, opcional `idempotencyKey`) |
| `GET` | `/api/v1/notifications` | Lista notificaciones (filtrables por `userId`, `status`, `channel`) |
| `GET` | `/api/v1/notifications/:id` | Detalle de una notificación |
| `DELETE` | `/api/v1/notifications/:id` | Cancela una notificación programada |
| `GET` | `/api/v1/notifications/stats` | Estadísticas agregadas por estado |
| `GET` | `/api/v1/delivery-destinations` | Destinos activos del usuario, con pistas enmascaradas |
| `PUT`/`DELETE` | `/api/v1/delivery-destinations/email` | Alta/baja del consentimiento de correo verificado |
| `PUT`/`DELETE` | `/api/v1/delivery-destinations/webpush` | Alta/baja del token push del navegador |
| `GET` | `/ws/notifications?userId=` | WebSocket de entrega; requiere subprotocolo `bearer,<token>` y `userId` igual al `sub` |

Con autenticación activa, REST exige `Authorization: Bearer <token>` y el WebSocket
el subprotocolo `bearer`. Un `userId` ajeno responde `403`; un recurso de otro
usuario responde `404`; los límites responden `429` con `Retry-After`.

Contrato OpenAPI 3: `specs/006-external-delivery-channels/contracts/openapi.delta.yaml`
sobre `specs/004-gcp-production-deployment/contracts/openapi.yaml` (copia servida en `/api/v1/openapi.yaml`, versión 1.3.0).

## Tests

```sh
cd backend && mvn test
cd frontend && npm test
cd frontend && npm run build
cd frontend && npm run check:contrast
cd frontend && npm run check:bundle
```

- Backend: **123 tests** de actividades, ramas del workflow y métricas; `mvn test` pasa.
- Frontend: **20 archivos / 158 tests** de filtrado, errores de API, formulario, lista, paginación, reconexión WebSocket, estados, teclado, accesibilidad (axe), temas e idiomas. `check:contrast` pasa 30/30 y `check:bundle` exige ≤ 200 KB gzip para la entrada del dashboard.

### Idiomas

La interfaz arranca en español y se cambia a inglés desde el botón del header (`EN` / `ES`), sin recargar.

- Los textos viven en `frontend/src/copy.js`, en `CATALOGUES.es` y `CATALOGUES.en`.
- Ambos catálogos deben tener exactamente las mismas claves; `translation-completeness.test.jsx` falla si falta una o queda vacía.
- Para añadir o cambiar una cadena: edita las dos entradas con la misma clave y usa `copy.CLAVE` desde el componente (`useLocale()` de `frontend/src/i18n.jsx`).
- La preferencia se guarda en `localStorage` (`locale`) y también actualiza `<html lang>` y el título del documento.
- Las etiquetas del proveedor FirebaseUI siguen en inglés; es la excepción documentada.

## End-to-end

Con el stack levantado desde la raíz del repositorio:

```sh
node e2e/run.mjs
```

El runner cubre: happy path, duplicados idempotentes, cancel antes y después de la entrega, offline-then-reconnect y comportamiento con Temporal no disponible. Imprime `E2E PASS` o `E2E FAIL: <reason>` y sale con código no-cero en fallo. `--break-delivery` programa una notificación, detiene el backend y espera que la entrega falle (exit 1).

### Web push

El escenario de push necesita un proyecto FCM real y Playwright:

```sh
npm install --prefix e2e
E2E_FCM_PROJECT_ID=... E2E_FCM_VAPID_PUBLIC_KEY=... \
E2E_FIREBASE_API_KEY=... E2E_FIREBASE_APP_ID=... \
E2E_FIREBASE_MESSAGING_SENDER_ID=... E2E_TOKEN=... \
node e2e/push.mjs
```

Registra el token, programa un envío `webpush`, cierra la página, comprueba que
el service worker muestra una sola notificación y que los logs no contienen el
token ni el cuerpo. Sin configuración FCM el escenario se salta con un aviso.

## Kubernetes y producción

El despliegue de producción usa GKE para API, worker, Temporal y el collector,
Cloud Run para el frontend, Cloud SQL privado, Pub/Sub, Identity Platform,
cert-manager y External Secrets. Los manifiestos base están en `k8s/base/` y
los overlays en `k8s/overlays/{staging,production}`:

```sh
kubectl kustomize k8s/overlays/staging
kubectl kustomize k8s/overlays/production
```

El workflow `.github/workflows/cd-staging.yml` aplica Terraform, espera
secretos/certificados, ejecuta la migración, aplica el schema de Temporal,
instala el chart `1.8.0` y despliega. `cd-production.yml` promueve los mismos
digests con aprobación manual. No se aplica `kubectl apply -f k8s/` directo.

Runbooks: [alerting](ops/runbooks/alerting.md), [Temporal](ops/runbooks/temporal-failure.md),
[base de datos](ops/runbooks/database-failover.md), [rollback](ops/runbooks/release-rollback.md),
[cutover](ops/runbooks/cutover.md). La arquitectura y promoción están en
[infra/README.md](infra/README.md) y [quickstart](specs/004-gcp-production-deployment/quickstart.md).

## Documentación

- [DESIGN.md](DESIGN.md) — sistema visual, accesibilidad y evidencia de rendimiento del rediseño
- [Quickstart](specs/004-gcp-production-deployment/quickstart.md) — despliegue GCP, configuración y validación
- [Configuration contract](specs/004-gcp-production-deployment/contracts/configuration.md) — base 004; los canales externos y sus variables se documentan en [Spec 006](specs/006-external-delivery-channels/spec.md)
- [Runbook de canales externos](ops/runbooks/external-delivery.md) — activación, canary, drenaje y rollback
- [Spec 005](specs/005-frontend-redesign/spec.md) · [Plan](specs/005-frontend-redesign/plan.md) · [Tasks](specs/005-frontend-redesign/tasks.md) — rediseño, paginación, cabecera, entrega en vivo y estados de resultado
- [Spec 004](specs/004-gcp-production-deployment/spec.md) · [Plan](specs/004-gcp-production-deployment/plan.md) · [Tasks](specs/004-gcp-production-deployment/tasks.md)
- [Quickstart legacy](specs/003-release-readiness/quickstart.md) — flujos detallados y salida esperada
- [Spec scheduled notifications](specs/001-scheduled-notifications/spec.md) · [Plan](specs/001-scheduled-notifications/plan.md) · [Tasks](specs/001-scheduled-notifications/tasks.md)
- [Spec durable delivery (Temporal)](specs/002-add-temporal-durable-delivery/spec.md) · [Plan](specs/002-add-temporal-durable-delivery/plan.md) · [Tasks](specs/002-add-temporal-durable-delivery/tasks.md)
- [Spec release readiness](specs/003-release-readiness/spec.md) · [Plan](specs/003-release-readiness/plan.md) · [Tasks](specs/003-release-readiness/tasks.md)
- [Evidence](specs/003-release-readiness/evidence/) — E2E, observabilidad, constitución y resultados de Kubernetes
