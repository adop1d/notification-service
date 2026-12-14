package com.notifications;

import com.notifications.api.CorsPolicy;
import com.notifications.api.NotificationVerticle;
import com.notifications.auth.AuthHandler;
import com.notifications.auth.JwksCache;
import com.notifications.auth.TokenVerifier;
import com.notifications.config.AppConfig;
import com.notifications.config.ConfigurationException;
import com.notifications.delivery.DeliveryBus;
import com.notifications.delivery.DeliveryConsumer;
import com.notifications.delivery.LocalDeliveryBus;
import com.notifications.delivery.PubSubDeliveryBus;
import com.notifications.observability.StructuredLogger;
import com.notifications.observability.Telemetry;
import com.notifications.persistence.DataSourceFactory;
import com.notifications.persistence.NotificationRepository;
import com.notifications.persistence.WebSocketPresenceRepository;
import com.notifications.ratelimit.TokenBucketRateLimiter;
import com.notifications.temporal.NotificationDeliveryWorkflowImpl;
import com.notifications.temporal.activities.*;
import com.notifications.delivery.providers.ProviderFactory;
import com.notifications.identity.IdentityEmailResolver;
import com.notifications.identity.IdentityPlatformEmailResolver;
import com.notifications.persistence.DeliveryDestinationRepository;
import com.notifications.websocket.WebSocketSessionManager;

import io.vertx.core.AbstractVerticle;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServerOptions;

import io.opentelemetry.api.OpenTelemetry;
import io.grpc.netty.shaded.io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.shaded.io.netty.handler.ssl.SslContext;
import io.opentelemetry.instrumentation.jdbc.datasource.JdbcTelemetry;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowClientOptions;
import io.temporal.opentelemetry.OpenTelemetryPlugin;
import io.temporal.serviceclient.RpcRetryOptions;
import io.temporal.serviceclient.WorkflowServiceStubs;
import io.temporal.serviceclient.WorkflowServiceStubsOptions;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactory;
import io.temporal.worker.WorkerFactoryOptions;
import io.temporal.worker.WorkerOptions;

import javax.sql.DataSource;

import java.io.File;
import java.sql.Connection;
import java.time.Duration;
import java.util.Map;

/**
 * Vert.x entry point. Reads the complete configuration before opening any
 * socket, then starts the API, the Temporal worker, or both according to
 * SERVICE_ROLE. Fail-fast: an invalid value or unreachable Temporal server
 * fails deployment so the process exits non-zero.
 */
public class MainVerticle extends AbstractVerticle {

    private final Map<String, String> environment;
    private final StructuredLogger log = new StructuredLogger("startup");
    private DataSource dataSource;
    private WorkerFactory workerFactory;
    private WorkflowServiceStubs serviceStubs;
    private DeliveryBus deliveryBus;
    private OpenTelemetryPlugin otelPlugin;

    public MainVerticle() {
        this(System.getenv());
    }

    MainVerticle(Map<String, String> environment) {
        this.environment = Map.copyOf(environment);
    }

    @Override
    public void start(Promise<Void> startPromise) {
        AppConfig config;
        try {
            config = AppConfig.fromEnvironment(environment);
        } catch (ConfigurationException e) {
            startPromise.fail(e.getMessage());
            return;
        }
        Telemetry.initialize(config);

        DataSource source;
        try {
            source = createDataSource(config);
        } catch (Exception e) {
            startPromise.fail("Failed to create PostgreSQL pool: " + e.getMessage());
            return;
        }
        dataSource = source;
        DataSource instrumented = source;
        if (source != null && Telemetry.current() != null) {
            OpenTelemetry otel = Telemetry.current().openTelemetry();
            instrumented = JdbcTelemetry.create(otel).wrap(source);
        }

        DataSource connected = instrumented;
        connectDataSource(connected)
            .compose(ignored -> connectTemporal(config))
            .onComplete(ar -> {
                if (ar.failed()) {
                    closeDataSource();
                    startPromise.fail(ar.cause().getMessage());
                    return;
                }
                startServices(config, connected, ar.result(), startPromise);
            });
    }

    private Future<Void> connectDataSource(DataSource source) {
        if (source == null) {
            return Future.succeededFuture();
        }
        return vertx.<Void>executeBlocking(() -> {
                try (Connection ignored = source.getConnection()) {
                    return null;
                }
            })
            .recover(error -> Future.failedFuture(
                "PostgreSQL unavailable: " + error.getMessage()));
    }

    /**
     * Connects eagerly so an unreachable Temporal server fails startup instead
     * of surfacing on the first schedule request. Tests override this seam.
     */
    protected Future<WorkflowClient> connectTemporal(AppConfig config) {
        String address = config.temporalAddress();
        try {
            WorkflowServiceStubsOptions.Builder stubsOpts =
                WorkflowServiceStubsOptions.newBuilder()
                    .setTarget(address)
                    .setRpcTimeout(Duration.ofSeconds(5))
                    .setRpcRetryOptions(
                        RpcRetryOptions.newBuilder()
                            .setExpiration(Duration.ofSeconds(5))
                            .build());
            otelPlugin = OpenTelemetryPlugin.newBuilder()
                .setOpenTelemetry(Telemetry.current().openTelemetry())
                .setServiceName(config.otelServiceName())
                .build();
            otelPlugin.configureServiceStubs(stubsOpts);
            if (config.temporalTlsEnabled()) {
                stubsOpts.setSslContext(clientSslContext(config));
            }
            serviceStubs = WorkflowServiceStubs.newServiceStubs(stubsOpts.build());
        } catch (Exception e) {
            return Future.failedFuture("Temporal server unavailable at " + address
                + " — durable orchestration requires Temporal. Start Temporal and retry: "
                + e.getMessage());
        }

        return vertx.executeBlocking(() -> {
                serviceStubs.connect(Duration.ofSeconds(5));
                return serviceStubs;
            })
            .map(stubs -> {
                WorkflowClientOptions.Builder clientOpts = WorkflowClientOptions.newBuilder();
                otelPlugin.configureWorkflowClient(clientOpts);
                return WorkflowClient.newInstance(stubs, clientOpts.build());
            })
            .recover(error -> Future.failedFuture("Temporal server unavailable at " + address
                + " — durable orchestration requires Temporal. Start Temporal and retry: "
                + error.getMessage()));
    }

    /**
     * mTLS to the Temporal frontend: the frontend verifies this client cert,
     * and we verify the server against the cluster CA.
     */
    private SslContext clientSslContext(AppConfig config) throws Exception {
        return GrpcSslContexts.forClient()
            .trustManager(new File(config.temporalTlsCaPath()))
            .keyManager(new File(config.temporalTlsCertPath()),
                new File(config.temporalTlsKeyPath()))
            .build();
    }

    /** Tests override this seam; production uses the validated Cloud SQL connection. */
    protected DataSource createDataSource(AppConfig config) {
        return DataSourceFactory.create(config.postgresUrl(), config.postgresUser(),
            config.postgresPassword(), config.postgresSslRootCertPath(),
            config.dbPoolMaxSize(), config.dbPoolMinIdle());
    }

    private void startServices(AppConfig config, DataSource source,
                               WorkflowClient workflowClient, Promise<Void> startPromise) {
        String instanceId = System.getenv().getOrDefault("POD_NAME",
            System.getenv().getOrDefault("HOSTNAME", "local"));
        WebSocketPresenceRepository presence = new WebSocketPresenceRepository(source);
        WebSocketSessionManager sessionManager =
            new WebSocketSessionManager(vertx, presence, instanceId);
        NotificationRepository repository = new NotificationRepository(source);
        DeliveryDestinationRepository destinations = new DeliveryDestinationRepository(source);

        boolean apiRole = "api".equals(config.serviceRole()) || "all".equals(config.serviceRole());
        boolean workerRole = "worker".equals(config.serviceRole())
            || "all".equals(config.serviceRole());

        createDeliveryBus(config, instanceId).onComplete(busAr -> {
            if (busAr.failed()) {
                closeDataSource();
                startPromise.fail("Failed to start delivery transport: "
                    + busAr.cause().getMessage());
                return;
            }
            deliveryBus = busAr.result();
            startWorkerAndApi(config, repository, destinations, presence, sessionManager,
                workflowClient, apiRole, workerRole, startPromise);
        });
    }

    private Future<DeliveryBus> createDeliveryBus(AppConfig config, String instanceId) {
        if (!"pubsub".equals(config.deliveryTransport())) {
            return Future.succeededFuture(new LocalDeliveryBus());
        }
        PubSubDeliveryBus bus = PubSubDeliveryBus.create(new PubSubDeliveryBus.Options(
            config.pubsubProjectId(), config.pubsubTopic(), config.pubsubSubscriptionPrefix(),
            instanceId, config.pubsubAckDeadlineSeconds(),
            config.pubsubMessageRetentionSeconds(),
            (int) config.pubsubSubscriptionTtlSeconds(), true
        ));
        return bus.start().map(bus);
    }

    private void startWorkerAndApi(AppConfig config, NotificationRepository repository,
                                   DeliveryDestinationRepository destinations,
                                   WebSocketPresenceRepository presence,
                                   WebSocketSessionManager sessionManager,
                                   WorkflowClient workflowClient, boolean apiRole,
                                   boolean workerRole, Promise<Void> startPromise) {
        if (workerRole && workflowClient != null) {
            try {
                WorkerOptions workerOptions = WorkerOptions.newBuilder()
                    .setMaxConcurrentActivityExecutionSize(
                        config.workerMaxConcurrentActivities())
                    .setMaxConcurrentWorkflowTaskExecutionSize(
                        config.workerMaxConcurrentWorkflowTasks())
                    .build();
                WorkerFactoryOptions.Builder factoryOptions = WorkerFactoryOptions.newBuilder();
                if (otelPlugin != null) {
                    otelPlugin.configureWorkerFactory(factoryOptions);
                }
                WorkerFactory factory = otelPlugin == null
                    ? WorkerFactory.newInstance(workflowClient)
                    : WorkerFactory.newInstance(workflowClient, factoryOptions.build());
                Worker worker = factory.newWorker("notification-delivery-task-queue",
                    workerOptions);
                worker.registerWorkflowImplementationTypes(NotificationDeliveryWorkflowImpl.class);
                ProviderFactory providerFactory = ProviderFactory.fromConfig(config, vertx);
                log.info("provider_configuration_changed",
                    "provider", config.externalDeliveryProvider());
                IdentityEmailResolver identityResolver = null;
                if ("resend".equals(config.externalDeliveryProvider())) {
                    String projectId = config.fcmProjectId().isBlank()
                        ? config.authAudience() : config.fcmProjectId();
                    identityResolver = new IdentityPlatformEmailResolver(
                        java.net.http.HttpClient.newBuilder()
                            .connectTimeout(Duration.ofMillis(
                                config.externalDeliveryAttemptTimeoutMs()))
                            .build(),
                        projectId,
                        IdentityPlatformEmailResolver.applicationDefaultCredentials(),
                        Duration.ofMillis(config.externalDeliveryAttemptTimeoutMs()));
                }
                worker.registerActivitiesImplementations(
                    new CheckConnectionActivity(presence),
                    new PushWebSocketActivity(deliveryBus, repository),
                    new PersistDeliveryActivity(repository),
                    new RetryWithBackoffActivity(config.retryInitialBackoffMs()),
                    new SendExternalNotificationActivity(providerFactory, destinations,
                        identityResolver)
                );
                factory.start();
                workerFactory = factory;
                log.info("temporal_worker_started", "temporal.address", config.temporalAddress());
            } catch (Exception e) {
                closeDataSource();
                startPromise.fail("Failed to start Temporal worker: " + e.getMessage());
                return;
            }
        }

        if (apiRole) {
            boolean authEnabled = "identity-platform".equals(config.authMode());
            AuthHandler authHandler = null;
            TokenBucketRateLimiter rateLimiter = null;
            if (authEnabled) {
                JwksCache jwks = JwksCache.remote(config.authJwksUrl(), Duration.ofMinutes(5));
                authHandler = new AuthHandler(new TokenVerifier(
                    config.authIssuer(), config.authAudience(), jwks, Duration.ofSeconds(60)));
                rateLimiter = new TokenBucketRateLimiter(
                    config.rateLimitRequestsPerMinute(),
                    config.rateLimitIpRequestsPerMinute(),
                    config.rateLimitBurst(),
                    config.wsHandshakeRatePerMinute());
            }
            CorsPolicy corsPolicy = config.corsAllowedOrigins().isEmpty()
                ? null : new CorsPolicy(config.corsAllowedOrigins(), false);
            HttpServerOptions serverOptions = new HttpServerOptions()
                .setIdleTimeout(config.wsIdleTimeoutSeconds())
                .setMaxWebSocketFrameSize((int) config.wsMaxFrameBytes())
                .setMaxWebSocketMessageSize((int) config.wsMaxMessageBytes());
            NotificationVerticle apiVerticle = new NotificationVerticle(
                repository, sessionManager, workflowClient,
                config.httpPort(), config.shutdownGraceSeconds(),
                authHandler, corsPolicy, rateLimiter, serverOptions,
                config.externalDeliveryProvider(), destinations,
                config.externalDeliveryMaxAttempts()
            );
            new DeliveryConsumer(repository, sessionManager, deliveryBus,
                config.pubsubTopic()).start().onComplete(consumerAr -> {
                if (consumerAr.failed()) {
                    startPromise.fail("Failed to start delivery consumer: "
                        + consumerAr.cause().getMessage());
                    return;
                }
                vertx.deployVerticle(apiVerticle).onComplete(ar -> {
                    if (ar.succeeded()) {
                        startPromise.complete();
                        log.info("api_started", "http.port", config.httpPort());
                    } else {
                        startPromise.fail(ar.cause());
                    }
                });
            });
        } else {
            startPromise.complete();
        }
    }

    @Override
    public void stop(Promise<Void> stopPromise) {
        if (deliveryBus != null) {
            deliveryBus.close();
        }
        if (workerFactory != null) {
            workerFactory.shutdown();
        }
        if (serviceStubs != null) {
            serviceStubs.shutdown();
        }
        closeDataSource();
        stopPromise.complete();
    }

    private void closeDataSource() {
        if (dataSource instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception ignored) {
                // Shutdown continues; the process is exiting.
            }
        }
        dataSource = null;
    }

    public static void main(String[] args) {
        Vertx vertx = Vertx.vertx();
        vertx.deployVerticle(new MainVerticle(), ar -> {
            if (ar.succeeded()) {
                new StructuredLogger("startup").info("main_started");
            } else {
                System.err.println("Failed to deploy MainVerticle: " + ar.cause().getMessage());
                // A failed deployment must terminate the JVM so the container
                // runtime restarts it instead of reporting a healthy process.
                System.exit(1);
            }
        });
    }
}
