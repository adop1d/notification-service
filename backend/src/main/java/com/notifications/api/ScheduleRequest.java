package com.notifications.api;

/**
 * Request DTO for scheduling a notification, per contracts/openapi.yaml ScheduleRequest.
 * channel defaults to "websocket" (MVP only channel).
 */
public record ScheduleRequest(
    String userId,
    String title,
    String body,
    String scheduledAt,
    String channel
) {
    public ScheduleRequest {
        if (channel == null || channel.isBlank()) {
            channel = "websocket";
        }
    }
}
