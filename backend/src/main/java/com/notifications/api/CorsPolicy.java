package com.notifications.api;

import io.vertx.core.Handler;
import io.vertx.ext.web.RoutingContext;

import java.util.List;
import java.util.Set;

/**
 * One origin allowlist for REST CORS and WebSocket upgrades. Preflight
 * advertises only bearer/content/idempotency headers and exposes Retry-After.
 */
public class CorsPolicy {

    private static final String ALLOWED_METHODS = "GET,POST,DELETE,OPTIONS";
    private static final String ALLOWED_HEADERS =
        "Authorization,Content-Type,Idempotency-Key";

    private final Set<String> allowedOrigins;
    private final boolean requireWebSocketOrigin;

    public CorsPolicy(List<String> allowedOrigins) {
        this(allowedOrigins, true);
    }

    public CorsPolicy(List<String> allowedOrigins, boolean requireWebSocketOrigin) {
        this.allowedOrigins = Set.copyOf(allowedOrigins);
        this.requireWebSocketOrigin = requireWebSocketOrigin;
    }

    public Handler<RoutingContext> rest() {
        return rc -> {
            String origin = rc.request().getHeader("Origin");
            if (origin == null) {
                rc.next();
                return;
            }
            if (!allowedOrigins.contains(origin)) {
                rc.response().setStatusCode(403).end();
                return;
            }

            rc.response()
                .putHeader("Access-Control-Allow-Origin", origin)
                .putHeader("Vary", "Origin")
                .putHeader("Access-Control-Expose-Headers", "Retry-After");

            if ("OPTIONS".equalsIgnoreCase(rc.request().method().name())
                && rc.request().getHeader("Access-Control-Request-Method") != null) {
                rc.response().setStatusCode(204)
                    .putHeader("Access-Control-Allow-Methods", ALLOWED_METHODS)
                    .putHeader("Access-Control-Allow-Headers", ALLOWED_HEADERS)
                    .putHeader("Access-Control-Max-Age", "600")
                    .end();
                return;
            }
            rc.next();
        };
    }

    public Handler<RoutingContext> websocket() {
        return rc -> {
            String origin = rc.request().getHeader("Origin");
            if (origin == null) {
                if (requireWebSocketOrigin) {
                    rc.response().setStatusCode(403).end();
                } else {
                    rc.next();
                }
                return;
            }
            if (!allowedOrigins.contains(origin)) {
                rc.response().setStatusCode(403).end();
                return;
            }
            rc.next();
        };
    }
}
