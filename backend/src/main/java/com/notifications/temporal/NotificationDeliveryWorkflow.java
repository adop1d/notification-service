package com.notifications.temporal;

import io.temporal.workflow.WorkflowInterface;
import io.temporal.workflow.WorkflowMethod;
import io.temporal.workflow.SignalMethod;

import java.time.Instant;

/**
 * Temporal workflow orchestrating the delivery lifecycle of a single notification.
 * States: scheduled -> (timer fires) -> check connection -> push -> persist delivery,
 * with retry/backoff on failure and external cancel signal support.
 */
@WorkflowInterface
public interface NotificationDeliveryWorkflow {

    @WorkflowMethod
    void run(NotificationDeliveryInput input);

    @SignalMethod
    void cancel();
}

/** Input to the delivery workflow. */
record NotificationDeliveryInput(
    String notificationId,
    String userId,
    Instant scheduledAt,
    String title,
    String body
) {}
