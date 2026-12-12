package com.notifications.testsupport;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Loads the environment fixtures under {@code src/test/resources/config}. */
public final class EnvFixtures {

    private EnvFixtures() {
    }

    public static Map<String, String> load(String name) {
        try (InputStream in = EnvFixtures.class.getResourceAsStream("/config/" + name + ".env")) {
            if (in == null) {
                throw new IllegalArgumentException("Missing config fixture: " + name);
            }
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            Map<String, String> env = new LinkedHashMap<>();
            for (String line : text.split("\\R")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                int separator = trimmed.indexOf('=');
                if (separator <= 0) {
                    throw new IllegalArgumentException("Invalid fixture line: " + line);
                }
                env.put(trimmed.substring(0, separator).trim(),
                    trimmed.substring(separator + 1).trim());
            }
            return env;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Map<String, String> production() {
        return load("production-valid");
    }

    public static Map<String, String> local() {
        return load("local-valid");
    }
}
