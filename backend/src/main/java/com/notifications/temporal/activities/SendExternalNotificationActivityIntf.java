package com.notifications.temporal.activities;

import com.notifications.delivery.ExternalDeliveryRequest;
import com.notifications.delivery.ExternalDeliveryResult;
import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;

/** One provider attempt for an external channel. */
@ActivityInterface
public interface SendExternalNotificationActivityIntf {

    @ActivityMethod
    ExternalDeliveryResult send(ExternalDeliveryRequest request);
}
