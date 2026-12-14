<div align="center">

<img src="frontend/public/favicon.svg" width="88" alt="Notification Scheduler" />

<h1>Notification Scheduler</h1>

<p><strong>Programa una notificación. Cierra el panel. Llega igual.</strong></p>

<p>
  <a href="https://openjdk.org/"><img src="https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white" alt="Java 21" /></a>
  <a href="https://react.dev/"><img src="https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=0B1F2A" alt="React 19" /></a>
  <a href="https://temporal.io/"><img src="https://img.shields.io/badge/Temporal-durable%20workflows-000000" alt="Temporal" /></a>
  <a href="https://www.postgresql.org/"><img src="https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white" alt="PostgreSQL 16" /></a>
  <a href="https://docs.docker.com/compose/"><img src="https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white" alt="Docker Compose" /></a>
</p>

</div>

Servicio full-stack de notificaciones programadas con entrega durable. La API
persiste el mensaje, Temporal espera la hora, gestiona cancelaciones y
reintentos, y el backend lo entrega por WebSocket o por un proveedor externo
(Resend para correo, FCM para push). El panel React muestra el estado en vivo y
explica qué pasó.

## Elige tu camino

| Necesito | Empieza por | Resultado |
|---|---|---|
| Probar la app en dos minutos | [Inicio rápido](#inicio-rápido) | Stack local completo con Docker Compose |
| Entender la entrega | [Cómo funciona](#cómo-funciona) | WebSocket, Temporal y semántica de estados |
| Activar correo o push | [Canales externos](#canales-externos) | Proveedor, consentimiento y límites |
| Desplegar en GCP | [Despliegue](#despliegue) | GKE, Cloud Run, Terraform y CI/CD |
| Contribuir o auditar | [Tests](#tests) y [Documentación](#documentación) | Suites, specs y runbooks |

## La aplicación

![Panel de notificaciones](docs/screenshots/frontend.png)

Programas desde la barra lateral y ves la actividad en la misma pantalla. En
local la autenticación está desactivada y la sesión usa `local-user`; no hay que
escribir ningún identificador.

<details>
<summary>Detalles de la interfaz</summary>

La actividad es una lista de filas unidas por separadores de 1 px (no tarjetas
separadas): título y estado juntos, vista corta del cuerpo y un pie con las
horas etiquetadas (**Programada para** / **Entregada el**) y las acciones. Los
intentos, el identificador y el motivo de error viven en **Detalles técnicos**.

En escritorio el formulario ocupa una barra lateral de 320–380 px, se queda
visible al desplazarse y solo hace scroll interno si la pantalla es más baja.
Por debajo de 1024 px se apilan y el formulario ocupa el ancho completo.

La lista se pagina de 8 en 8 en el cliente. Al cambiar filtros o de cuenta vuelve
a la página 1; una entrega en vivo no cambia la página. La cabecera agrupa
cuenta, selector **ES / EN**, tema (**Claro** / **Oscuro**) y estado **En vivo**.
En móvil usa dos filas compactas y conserva objetivos táctiles de 44 px.

</details>

## Inicio rápido

Desde la raíz del repositorio:

```sh
docker compose up --build
```

Un solo comando levanta PostgreSQL, ejecuta Flyway en el servicio one-shot
`migrate`, arranca Temporal, el backend y la UI. El backend espera a la
migración antes de abrir el puerto HTTP.

| Servicio | URL |
|---|---|
| UI | <http://localhost:3000> |
| API y health | <http://localhost:8080/health> |
| Contrato OpenAPI | <http://localhost:8080/api/v1/openapi.yaml> |
| Temporal UI | <http://localhost:8082> |

Programa una notificación unos segundos adelante y mantén el panel abierto: la
fila pasa de `scheduled` a `delivered` cuando llega el WebSocket. En staging y
producción la autenticación usa Identity Platform.

## Cómo funciona

1. La API valida `userId`, título, cuerpo, hora futura y canal; persiste la fila
   y arranca un workflow de Temporal.
2. El workflow espera la hora programada, comprueba cancelaciones y elige la
   rama de entrega. El canal se fija al crear la notificación y no cambia.
3. `websocket` publica en la conexión autenticada. `email` y `webpush` llaman a
   un proveedor externo, con reintentos y backoff; nunca hay fallback entre
   canales ni proveedores.

`delivered` significa que la entrega fue aceptada (por el WebSocket o por el
proveedor). En canales externos no garantiza que quedara en la bandeja o que el
sistema operativo lo mostrara.

En WebSocket, si nadie estaba conectado durante la ventana de reintentos la fila
queda `undelivered`; si hubo conexión y el push falló, queda `failed`. Son 12
intentos con backoff exponencial topado en 30 s. En canales externos el máximo
es configurable (`EXTERNAL_DELIVERY_MAX_ATTEMPTS`, 5 por defecto) y el estado
final es `delivered` o `failed`.

## Canales externos

| Canal | Entrega | Requisito |
|---|---|---|
| `websocket` | Panel abierto | Conexión autenticada |
| `email` | Resend | Correo verificado en la identidad y consentimiento |
| `webpush` | FCM | Permiso del navegador y token registrado |

`EXTERNAL_DELIVERY_PROVIDER` elige exactamente un proveedor: `none`, `resend` o
`fcm`. `none` es el valor local por defecto y rechaza esos canales con
`channel_not_active`. El correo solo puede ser el verificado en la identidad del
usuario, nunca un destinatario libre. Los errores se exponen con códigos
estables (`consent_required`, `destination_unverified`, `provider_rejected`,
`provider_unavailable`, …) sin cuerpo crudo del proveedor ni datos personales.

Para probar Resend sin GCP existe un test opt-in:

```sh
cd backend
RESEND_API_KEY=... RESEND_TEST_TO=... mvn -Dtest=ResendEmailProviderLiveTest test
```

`.env.example` documenta las variables locales. La activación completa y el
rollback están en el [runbook de canales externos](ops/runbooks/external-delivery.md).

## Stack

| Capa | Tecnología | Papel |
|---|---|---|
| API | Java 21 + Vert.x 4.5.11 | REST, WebSocket y OpenAPI en el mismo puerto |
| Orquestación | Temporal | Workflows durables, cancelación y reintentos |
| Entrega | WebSocket + Pub/Sub | Push al navegador; cada réplica consume su suscripción |
| Persistencia | PostgreSQL 16 | Notificaciones, destinos, presencia e historial |
| Auth | Identity Platform (OIDC) | Bearer en REST y handshake WebSocket; ownership por `sub` |
| Frontend | React 19 + Vite 6 + nginx | UI con configuración runtime |
| Observabilidad | OpenTelemetry + Prometheus/Grafana | Spans, logs redactados, métricas y alertas |
| Deploy | Docker Compose · GKE + Cloud Run | Local; CI/CD con digests y aprobación de producción |

## API

| Método | Ruta | Descripción |
|---|---|---|
| `POST` | `/api/v1/notifications` | Programa una notificación (`userId`, `title`, `body`, `scheduledAt`, `channel`, opcional `idempotencyKey`) |
| `GET` | `/api/v1/notifications` | Lista; filtros `userId`, `status`, `channel` |
| `GET` | `/api/v1/notifications/:id` | Detalle |
| `DELETE` | `/api/v1/notifications/:id` | Cancela una notificación programada |
| `GET` | `/api/v1/notifications/stats` | Agregados por estado |
| `GET` | `/api/v1/delivery-destinations` | Destinos activos con pistas enmascaradas |
| `PUT`/`DELETE` | `/api/v1/delivery-destinations/email` | Alta/baja del consentimiento de correo |
| `PUT`/`DELETE` | `/api/v1/delivery-destinations/webpush` | Alta/baja del token push |
| `GET` | `/ws/notifications?userId=` | WebSocket; subprotocolo `bearer,<token>` y `userId` igual al `sub` |

Con autenticación activa, REST exige `Authorization: Bearer <token>`. Un
`userId` ajeno responde `403`; un recurso de otro usuario, `404`; los límites
responden `429` con `Retry-After`.

Contrato servido: `/api/v1/openapi.yaml`, versión 1.3.0. El delta de canales
externos está en
[`specs/006-external-delivery-channels/contracts/openapi.delta.yaml`](specs/006-external-delivery-channels/contracts/openapi.delta.yaml).

## Configuración y observabilidad

El backend lee el entorno una vez y valida todo antes de abrir un listener o
conectar con Temporal. Si falta o es inválido un valor de producción, falla con
un mensaje que nombra todas las variables afectadas, sin imprimir secretos. El
contrato está en
[`configuration.md`](specs/004-gcp-production-deployment/contracts/configuration.md).

```sh
docker compose -f docker-compose.yml -f docker-compose.observability.yml up -d --build
```

- Prometheus: <http://localhost:9090>; Grafana: <http://localhost:3001>, dashboard **Scheduled Notifications**.
- Base: `notifications_total{status}`, `notification_delivery_latency_seconds`, `websocket_connections_active`, `event_loop_lag_seconds`.
- Canales externos: `notification_external_delivery_total{channel,provider,outcome,error_code}`, `notification_external_delivery_latency_seconds`, `notification_destination_invalid_total{channel,reason}`.
- Alertas: [`k8s/observability/prometheus-rules.yaml`](k8s/observability/prometheus-rules.yaml).

## Tests

```sh
cd backend && mvn test
cd frontend && npm test
cd frontend && npm run build
cd frontend && npm run check:contrast
cd frontend && npm run check:bundle
```

- Backend: **172 tests** de repositorios, workflow, actividades, proveedores y métricas. El test live de Resend se salta sin credenciales.
- Frontend: **22 archivos / 172 tests** de formulario, lista, filtros, paginación, WebSocket, accesibilidad, temas e idiomas. `check:contrast` y `check:bundle` validan contraste y presupuesto de 200 KB gzip.
- E2E: `node e2e/run.mjs` cubre happy path, duplicados idempotentes, cancelación antes y después de la entrega, reconexión y Temporal no disponible.
- Web push: `node e2e/push.mjs` requiere un proyecto FCM real; sin configuración se salta con aviso.

### Idiomas

La UI arranca en español y cambia a inglés sin recargar. Los textos viven en
`frontend/src/copy.js`; ambos catálogos deben tener las mismas claves y
`translation-completeness.test.jsx` falla si falta una. La preferencia se guarda
en `localStorage` (`locale`) y actualiza `<html lang>`.

## Despliegue

Producción usa GKE para API, worker, Temporal y el collector; Cloud Run para el
frontend; Cloud SQL privado, Pub/Sub, Identity Platform, cert-manager y External
Secrets. Los manifiestos base están en `k8s/base/` y los overlays en
`k8s/overlays/{staging,production}`:

```sh
kubectl kustomize k8s/overlays/staging
kubectl kustomize k8s/overlays/production
```

`cd-staging.yml` aplica Terraform, espera secretos/certificados, ejecuta la
migración, aplica el schema de Temporal, instala el chart `1.8.0` y despliega.
`cd-production.yml` promueve los mismos digests con aprobación manual. No se
aplica `kubectl apply -f k8s/` directo.

Runbooks: [alerting](ops/runbooks/alerting.md),
[Temporal](ops/runbooks/temporal-failure.md),
[base de datos](ops/runbooks/database-failover.md),
[rollback](ops/runbooks/release-rollback.md),
[cutover](ops/runbooks/cutover.md). La arquitectura está en
[`infra/README.md`](infra/README.md).

## Documentación

| Documento | Contenido |
|---|---|
| [DESIGN.md](DESIGN.md) | Sistema visual, accesibilidad y rendimiento |
| [Quickstart GCP](specs/004-gcp-production-deployment/quickstart.md) | Despliegue, configuración y validación |
| [Configuration contract](specs/004-gcp-production-deployment/contracts/configuration.md) | Variables, defaults y fail-fast |
| [Runbook de canales externos](ops/runbooks/external-delivery.md) | Activación, canary, drenaje y rollback |
| [Operaciones pendientes](ops/runbooks/external-delivery-pending.md) | Tareas que requieren staging, FCM o backup |
| [Spec 006](specs/006-external-delivery-channels/spec.md) | Correo y push, consentimiento y exactly-once |
| [Spec 005](specs/005-frontend-redesign/spec.md) | Rediseño, paginación, cabecera y estados |
| [Spec 004](specs/004-gcp-production-deployment/spec.md) | GCP, Terraform, Kubernetes y CI/CD |
| [Specs 001–003](specs/) | Notificaciones programadas, Temporal y release readiness |
| [Evidencia](specs/003-release-readiness/evidence/) | E2E, observabilidad y resultados de Kubernetes |
