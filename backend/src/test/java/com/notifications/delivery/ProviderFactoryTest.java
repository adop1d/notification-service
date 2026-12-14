package com.notifications.delivery.providers;

import com.notifications.config.AppConfig;
import com.notifications.testsupport.EnvFixtures;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ProviderFactoryTest {

    @Test
    void noneBuildsAnInactiveDisabledProvider() {
        AppConfig config = AppConfig.fromEnvironment(EnvFixtures.local());
        ProviderFactory factory = ProviderFactory.fromConfig(config, null);

        assertFalse(factory.active());
        assertEquals("none", factory.providerName());
        assertEquals("provider_not_active",
            factory.provider().send(com.notifications.testsupport.ProviderFixtures
                    .emailRequest(java.util.UUID.randomUUID()))
                .toCompletionStage().toCompletableFuture().join().errorCode());
    }

    @Test
    void resendBuildsTheEmailProviderOnly() {
        Map<String, String> env = EnvFixtures.local();
        env.put("EXTERNAL_DELIVERY_PROVIDER", "resend");
        env.put("RESEND_API_KEY", "test-key");
        env.put("EMAIL_FROM_ADDRESS", "notifications@example.com");
        AppConfig config = AppConfig.fromEnvironment(env);

        ProviderFactory factory = ProviderFactory.fromConfig(config, null);

        assertTrue(factory.active());
        assertEquals("resend", factory.providerName());
        assertEquals("resend", factory.provider().name());
    }

    @Test
    void fcmBuildsThePushProviderOnly() {
        Map<String, String> env = EnvFixtures.local();
        env.put("EXTERNAL_DELIVERY_PROVIDER", "fcm");
        env.put("FCM_PROJECT_ID", "project-1");
        env.put("FCM_VAPID_PUBLIC_KEY", "public-key");
        AppConfig config = AppConfig.fromEnvironment(env);

        ProviderFactory factory = ProviderFactory.fromConfig(config, null);

        assertTrue(factory.active());
        assertEquals("fcm", factory.providerName());
        assertEquals("fcm", factory.provider().name());
    }
}
