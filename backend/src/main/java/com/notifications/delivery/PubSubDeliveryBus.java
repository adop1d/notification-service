package com.notifications.delivery;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.vertx.core.Future;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Pub/Sub transport for delivery events. Each backend replica owns a
 * per-replica subscription created before the replica becomes ready.
 *
 * <pre>
 * Event JSON: {"notificationId":"...", "attempt":1}
 * Attributes: eventType=notification.delivery, schemaVersion=1
 * </pre>
 */
public final class PubSubDeliveryBus implements DeliveryBus {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public record Options(String projectId, String topic, String subscriptionPrefix,
                          String instanceId, int ackDeadlineSeconds,
                          int messageRetentionSeconds, int subscriptionTtlSeconds,
                          boolean required) {}

    public interface Gateway {
        Future<Void> ensureSubscription(String subscription, String topic, int ackDeadline,
                                        int retention, int ttl);

        Future<Void> deleteSubscription(String subscription);

        Future<String> publish(String topic, String payload, Map<String, String> attributes);

        Future<Void> subscribe(Function<DeliveryEvent, Future<Void>> handler);

        Future<Void> close();
    }

    private final Options options;
    private final Gateway gateway;
    private final AtomicReference<Future<Void>> started = new AtomicReference<>();
    private final AtomicReference<Future<Void>> closed = new AtomicReference<>();
    private volatile Function<DeliveryEvent, Future<Void>> handler;

    public PubSubDeliveryBus(Options options, Gateway gateway) {
        this.options = options;
        this.gateway = gateway;
    }

    /** Creates the actual Google Cloud client. Used by MainVerticle after config validation. */
    public static PubSubDeliveryBus create(Options options) {
        return new PubSubDeliveryBus(options, new GoogleGateway(options.projectId()));
    }

    public String subscriptionId() {
        return options.subscriptionPrefix() + "-" + options.instanceId();
    }

    /**
     * Creates the per-replica subscription and subscribes this replica. Safe to
     * call more than once; all callers share the same future.
     */
    public Future<Void> start() {
        Future<Void> current = started.get();
        if (current != null) {
            return current;
        }
        Future<Void> created = gateway.ensureSubscription(subscriptionId(), options.topic(),
                options.ackDeadlineSeconds(), options.messageRetentionSeconds(),
                options.subscriptionTtlSeconds())
            .compose(ignored -> handler == null
                ? Future.succeededFuture()
                : gateway.subscribe(this::dispatch));
        if (!options.required()) {
            created = created.recover(error -> Future.succeededFuture());
        }
        if (started.compareAndSet(null, created)) {
            return created;
        }
        return started.get();
    }

    @Override
    public Future<Void> publish(DeliveryEvent event) {
        ObjectNode payload = MAPPER.createObjectNode();
        payload.put("notificationId", event.notificationId().toString());
        payload.put("attempt", event.attempt());
        Map<String, String> attributes = new HashMap<>();
        attributes.put("eventType", "notification.delivery");
        attributes.put("schemaVersion", "1");
        SpanContext context = Span.current().getSpanContext();
        if (context.isValid()) {
            attributes.put("traceparent", "00-" + context.getTraceId() + "-"
                + context.getSpanId() + "-" + (context.isSampled() ? "01" : "00"));
        }
        try {
            return gateway.publish(options.topic(), MAPPER.writeValueAsString(payload), attributes)
                .mapEmpty();
        } catch (Exception e) {
            return Future.failedFuture(e);
        }
    }

    @Override
    public Future<Void> subscribe(Function<DeliveryEvent, Future<Void>> handler) {
        this.handler = handler;
        if (started.get() != null) {
            return gateway.subscribe(this::dispatch);
        }
        return Future.succeededFuture();
    }

    private Future<Void> dispatch(DeliveryEvent event) {
        Function<DeliveryEvent, Future<Void>> current = handler;
        return current == null ? Future.succeededFuture() : current.apply(event);
    }

    @Override
    public Future<Void> close() {
        Future<Void> current = closed.get();
        if (current != null) {
            return current;
        }
        Future<Void> deletion = started.get() == null
            ? Future.succeededFuture()
            : gateway.deleteSubscription(subscriptionId());
        Future<Void> done = deletion
            .compose(ignored -> gateway.close())
            .recover(error -> gateway.close());
        if (closed.compareAndSet(null, done)) {
            return done;
        }
        return closed.get();
    }

    /**
     * Minimal Google Cloud implementation. Consumer messages are acked when the
     * handler future succeeds and nacked when it fails.
     */
    private static final class GoogleGateway implements Gateway {
        private final String projectId;
        private com.google.cloud.pubsub.v1.SubscriptionAdminClient subscriptions;
        private com.google.cloud.pubsub.v1.Publisher publisher;
        private com.google.cloud.pubsub.v1.Subscriber subscriber;
        private String subscriptionName;

        GoogleGateway(String projectId) {
            this.projectId = projectId;
        }

        @Override
        public Future<Void> ensureSubscription(String subscription, String topic, int ackDeadline,
                                               int retention, int ttl) {
            return Future.fromCompletionStage(java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    subscriptionName = subscriptionName(subscription);
                    subscriptions().createSubscription(com.google.pubsub.v1.Subscription.newBuilder()
                        .setName(subscriptionName)
                        .setTopic(topicName(topic))
                        .setAckDeadlineSeconds(ackDeadline)
                        .setMessageRetentionDuration(protobufDuration(retention))
                        .setExpirationPolicy(com.google.pubsub.v1.ExpirationPolicy.newBuilder()
                            .setTtl(protobufDuration(ttl))
                            .build())
                        .build());
                } catch (com.google.api.gax.rpc.AlreadyExistsException ignored) {
                    // Idempotent reuse after a restart.
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                return null;
            }));
        }

        @Override
        public Future<Void> deleteSubscription(String subscription) {
            return Future.fromCompletionStage(java.util.concurrent.CompletableFuture.runAsync(() -> {
                try {
                    subscriptions().deleteSubscription(subscriptionName(subscription));
                } catch (com.google.api.gax.rpc.NotFoundException ignored) {
                    // Already gone.
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }

        @Override
        public Future<String> publish(String topic, String payload,
                                      Map<String, String> attributes) {
            return Future.fromCompletionStage(java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    if (publisher == null) {
                        publisher = com.google.cloud.pubsub.v1.Publisher.newBuilder(topicName(topic))
                            .build();
                    }
                    com.google.pubsub.v1.PubsubMessage message =
                        com.google.pubsub.v1.PubsubMessage.newBuilder()
                            .setData(com.google.protobuf.ByteString.copyFromUtf8(payload))
                            .putAllAttributes(attributes)
                            .build();
                    return publisher.publish(message).get();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }

        @Override
        public Future<Void> subscribe(Function<DeliveryEvent, Future<Void>> handler) {
            return Future.fromCompletionStage(java.util.concurrent.CompletableFuture.runAsync(() -> {
                try {
                    if (subscriber == null) {
                        com.google.cloud.pubsub.v1.MessageReceiver receiver =
                            (message, consumer) -> {
                                DeliveryEvent event;
                                try {
                                    com.fasterxml.jackson.databind.JsonNode json =
                                        MAPPER.readTree(message.getData().toStringUtf8());
                                    event = new DeliveryEvent(
                                        java.util.UUID.fromString(json.get("notificationId").asText()),
                                        json.get("attempt").asInt());
                                } catch (Exception e) {
                                    consumer.ack();
                                    return;
                                }
                                handler.apply(event).onComplete(ar -> {
                                    if (ar.succeeded()) {
                                        consumer.ack();
                                    } else {
                                        consumer.nack();
                                    }
                                });
                            };
                        subscriber = com.google.cloud.pubsub.v1.Subscriber.newBuilder(
                                subscriptionName, receiver)
                            .build();
                    }
                    subscriber.startAsync();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }

        @Override
        public Future<Void> close() {
            return Future.fromCompletionStage(java.util.concurrent.CompletableFuture.runAsync(() -> {
                try {
                    if (subscriber != null) {
                        subscriber.stopAsync().awaitTerminated();
                    }
                    if (publisher != null) {
                        publisher.shutdown();
                    }
                    if (subscriptions != null) {
                        subscriptions.close();
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }

        private com.google.cloud.pubsub.v1.SubscriptionAdminClient subscriptions() throws Exception {
            if (subscriptions == null) {
                subscriptions = com.google.cloud.pubsub.v1.SubscriptionAdminClient.create();
            }
            return subscriptions;
        }

        private String topicName(String topic) {
            return com.google.pubsub.v1.ProjectTopicName.of(projectId, topic).toString();
        }

        private String subscriptionName(String subscription) {
            return com.google.pubsub.v1.ProjectSubscriptionName.of(projectId, subscription)
                .toString();
        }

        private static com.google.protobuf.Duration protobufDuration(int seconds) {
            return com.google.protobuf.Duration.newBuilder().setSeconds(seconds).build();
        }
    }
}
