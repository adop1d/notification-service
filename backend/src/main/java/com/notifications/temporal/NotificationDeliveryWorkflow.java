package com.notifications.temporal;

import io.temporal.workflow.WorkflowInterface;
import io.temporal.workflow.WorkflowMethod;
import io.temporal.workflow.SignalMethod;

/**
 * Temporal workflow orchestrating the delivery lifecycle of a single notification.
 * States: scheduled -> (timer fires) -> check connection -> push -> persist delivery,
 * with retry/backoff on failure and external cancel/reconnect signals.
 */
@WorkflowInterface
public interface NotificationDeliveryWorkflow {

    @WorkflowMethod
    void run(NotificationDeliveryInput input);

    @SignalMethod
    void cancel();

    @SignalMethod
    void reconnect();
}
