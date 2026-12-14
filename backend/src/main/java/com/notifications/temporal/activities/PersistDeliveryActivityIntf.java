package com.notifications.temporal.activities;

import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;

/**
 * Interface for persisting a delivery outcome to PostgreSQL.
 */
@ActivityInterface
public interface PersistDeliveryActivityIntf {

    @ActivityMethod
    void markSending(String notificationId);

    @ActivityMethod
    void persistDelivery(String notificationId, String status,
                         String deliveredAt, String errorMessage);

    /** Guarded external terminal write; default keeps old test fakes compiling. */
    @ActivityMethod
    default void persistExternalDelivered(String notificationId, String providerMessageId) {
        persistDelivery(notificationId, "delivered", java.time.Instant.now().toString(), null);
    }

    @ActivityMethod
    default void persistExternalFailed(String notificationId, String errorCode,
                                       String errorMessage) {
        persistDelivery(notificationId, "failed", java.time.Instant.now().toString(), errorMessage);
    }
}
