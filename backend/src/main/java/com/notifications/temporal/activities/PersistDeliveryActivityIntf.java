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
}
