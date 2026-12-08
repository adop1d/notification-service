package com.notifications.auth;

import com.notifications.observability.StructuredLogger;

import io.vertx.core.Handler;
import io.vertx.ext.web.RoutingContext;

import java.util.Arrays;
import java.util.List;

/**
 * Bearer authentication for REST and WebSocket upgrades. Tokens travel only
 * in {@code Authorization} or the {@code bearer} WebSocket subprotocol, never
 * in the query string.
 */
public class AuthHandler {

    private static final String CONTEXT_KEY = AuthContext.class.getName();
    private static final List<String> QUERY_TOKEN_PARAMS =
        List.of("token", "access_token", "id_token");
    private static final StructuredLogger LOG = new StructuredLogger("auth");

    private final TokenVerifier verifier;
    private final StructuredLogger log = new StructuredLogger("auth");

    public AuthHandler(TokenVerifier verifier) {
        this.verifier = verifier;
    }

    public Handler<RoutingContext> rest() {
        return rc -> {
            if (queryTokenPresent(rc)) {
                reject(rc, 401, "token must not be sent in the query string");
                return;
            }
            String authorization = rc.request().getHeader("Authorization");
            if (authorization == null
                || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
                reject(rc, 401, "missing bearer token");
                return;
            }
            authenticate(rc, authorization.substring(7).trim());
        };
    }

    public Handler<RoutingContext> websocket() {
        return rc -> {
            if (queryTokenPresent(rc)) {
                reject(rc, 401, "token must not be sent in the query string");
                return;
            }
            String header = rc.request().getHeader("Sec-WebSocket-Protocol");
            if (header == null) {
                reject(rc, 401, "missing bearer subprotocol");
                return;
            }
            List<String> protocols = Arrays.stream(header.split(","))
                .map(String::trim)
                .toList();
            if (protocols.size() != 2 || !"bearer".equalsIgnoreCase(protocols.get(0))) {
                reject(rc, 401, "missing bearer subprotocol");
                return;
            }
            authenticate(rc, protocols.get(1));
        };
    }

    private void authenticate(RoutingContext rc, String token) {
        if (token.isEmpty()) {
            reject(rc, 401, "missing bearer token");
            return;
        }
        try {
            rc.put(CONTEXT_KEY, verifier.verify(token));
            rc.next();
        } catch (AuthException e) {
            reject(rc, e.statusCode(), e.getMessage());
        }
    }

    private void reject(RoutingContext rc, int status, String reason) {
        log.warn("auth_failure", "auth.outcome", "rejected", "auth.reason", reason,
            "http.route", rc.normalizedPath());
        rc.response().setStatusCode(status)
            .putHeader("WWW-Authenticate", "Bearer")
            .putHeader("Content-Type", "application/json")
            .end("{\"error\":\"Unauthorized\"}");
    }

    public static AuthContext context(RoutingContext rc) {
        AuthContext context = rc.get(CONTEXT_KEY);
        if (context == null) {
            throw new AuthException(401, "missing authentication context");
        }
        return context;
    }

    /** A request that names another user is forbidden. */
    public static void requireSelf(RoutingContext rc, String requestedUserId) {
        if (requestedUserId == null || requestedUserId.isBlank()) {
            throw new AuthException(400, "userId is required");
        }
        if (!context(rc).subject().equals(requestedUserId)) {
            throw new AuthException(403, "userId does not match the authenticated subject");
        }
    }

    /** A resource owned by another user is reported as not found. */
    public static void requireRowOwner(RoutingContext rc, String ownerUserId) {
        if (!context(rc).subject().equals(ownerUserId)) {
            throw new AuthException(404, "Notification not found");
        }
    }

    /** Maps auth failures raised by route guards to HTTP responses. */
    public static void handleFailure(RoutingContext rc) {
        if (rc.response().ended()) {
            return;
        }
        Throwable failure = rc.failure();
        if (failure instanceof AuthException auth) {
            LOG.warn("authorization_denied", "auth.outcome", "denied",
                "http.status_code", auth.statusCode(),
                "http.route", rc.normalizedPath());
            rc.response().setStatusCode(auth.statusCode())
                .putHeader("Content-Type", "application/json");
            if (auth.statusCode() == 401) {
                rc.response().putHeader("WWW-Authenticate", "Bearer");
            }
            rc.response().end("{\"error\":\"" + auth.getMessage() + "\"}");
            return;
        }
        rc.response().setStatusCode(500)
            .putHeader("Content-Type", "application/json")
            .end("{\"error\":\"Internal server error\"}");
    }

    private static boolean queryTokenPresent(RoutingContext rc) {
        for (String param : QUERY_TOKEN_PARAMS) {
            if (rc.queryParams().contains(param)) {
                return true;
            }
        }
        return false;
    }
}
