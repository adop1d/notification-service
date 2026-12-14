package com.notifications.identity;

import io.vertx.core.Future;

import java.util.Optional;

/** Resolves the current verified email for a user (Identity Platform Admin API). */
public interface IdentityEmailResolver {

    Future<Optional<String>> resolveVerifiedEmail(String userId);
}
