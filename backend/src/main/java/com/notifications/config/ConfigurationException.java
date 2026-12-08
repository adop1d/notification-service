package com.notifications.config;

import java.util.List;

/**
 * Startup configuration failure. Carries every validation error so one run
 * reports all missing or contradictory variables.
 */
public class ConfigurationException extends RuntimeException {

    private final List<String> errors;

    public ConfigurationException(String appEnv, List<String> errors) {
        super("Invalid configuration for APP_ENV=" + appEnv + ": " + String.join("; ", errors));
        this.errors = List.copyOf(errors);
    }

    public List<String> errors() {
        return errors;
    }
}
